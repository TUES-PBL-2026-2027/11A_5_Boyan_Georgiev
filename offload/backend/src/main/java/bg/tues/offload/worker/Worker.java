package bg.tues.offload.worker;

import bg.tues.offload.execution.executor.AgentExecutor;
import bg.tues.offload.execution.executor.ProcessExecutor;
import bg.tues.offload.execution.executor.StepExecutor;
import bg.tues.offload.execution.executor.StepOutcome;
import bg.tues.offload.execution.executor.StepWork;
import bg.tues.offload.execution.web.ExecutionDtos.AssignmentResponse;
import bg.tues.offload.execution.web.ExecutionDtos.CompleteRequest;
import bg.tues.offload.execution.web.ExecutionDtos.OutputDto;
import bg.tues.offload.run.domain.AttemptState;
import bg.tues.offload.run.domain.ResultKind;
import bg.tues.offload.run.domain.StepKind;
import bg.tues.offload.worker.CoordinatorClient.RefusedException;
import bg.tues.offload.worker.CoordinatorClient.UnreachableException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The main loop of a machine: ask for a step, prepare its files, run it, hand in the result.
 *
 * <p>If the coordinator disappears while a step runs, the step continues. The result is kept
 * and sent when the coordinator is back. After a crash of the worker the interrupted step is
 * reported as failed and never silently started a second time.
 */
public class Worker implements Runnable, AutoCloseable {

	/** The console output is always returned under this name. */
	public static final String LOG_NAME = "log.txt";

	private static final Logger LOG = LoggerFactory.getLogger(Worker.class);

	private final WorkerConfig config;
	private final CoordinatorClient coordinator;
	private final ResourceProbe probe;
	private final Map<StepKind, StepExecutor> executors = new EnumMap<>(StepKind.class);
	private final Path stateFile;
	private final ScheduledExecutorService background = Executors.newScheduledThreadPool(2, runnable -> {
		Thread thread = new Thread(runnable, "offload-background");
		thread.setDaemon(true);
		return thread;
	});
	private volatile boolean reachable = true;

	public Worker(WorkerConfig config) {
		this(config, List.of(new ProcessExecutor(), new AgentExecutor(config.agentCommand())));
	}

	/** Executors are passed in, so a test can replace them, for example to simulate a GPU step. */
	Worker(WorkerConfig config, List<StepExecutor> executors) {
		this.config = config;
		this.coordinator = new CoordinatorClient(config);
		this.probe = new ResourceProbe(config);
		executors.forEach(executor -> this.executors.put(executor.kind(), executor));
		this.stateFile = config.data().resolve("claim.json");
	}

	@Override
	public void run() {
		try {
			Files.createDirectories(config.data());
			report(); // registers the machine before the first question for work
			background.scheduleWithFixedDelay(this::report, config.report().toMillis(), config.report().toMillis(),
					TimeUnit.MILLISECONDS);
			recover();
			while (!Thread.currentThread().isInterrupted()) {
				if (!workOnce()) {
					Thread.sleep(config.poll());
				}
			}
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
		catch (IOException ex) {
			throw new IllegalStateException("The worker cannot use its folder " + config.data(), ex);
		}
	}

	/** Asks for one step and does it. Returns {@code false} if there was nothing to do. */
	private boolean workOnce() throws IOException, InterruptedException {
		ClaimState state = ClaimState.load(stateFile).orElseGet(ClaimState::fresh);
		state.save(stateFile);
		AssignmentResponse assignment;
		try {
			var answer = coordinator.claim(state.claimKey());
			connected();
			if (answer.isEmpty()) {
				return false; // the unused key is asked with again
			}
			assignment = answer.get();
		}
		catch (RefusedException ex) {
			LOG.warn("No work: {}", ex.getMessage());
			Files.deleteIfExists(stateFile);
			return false;
		}
		catch (UnreachableException ex) {
			disconnected(ex);
			return false;
		}
		ClaimState received = state.received(new ClaimState.Work(assignment.runId(), assignment.seq(), assignment.attempt()));
		received.save(stateFile);
		LOG.info("Step {} of run {}, attempt {}: {}", assignment.seq(), assignment.runId(), assignment.attempt(),
				assignment.spec().profile());
		perform(assignment, received);
		Files.deleteIfExists(stateFile);
		return true;
	}

	private void perform(AssignmentResponse assignment, ClaimState state) throws IOException, InterruptedException {
		StepExecutor executor = executors.get(assignment.kind());
		WorkFolder folder = new WorkFolder(config.data(), state.work());
		AtomicBoolean cancelled = new AtomicBoolean();
		AtomicBoolean closed = new AtomicBoolean(); // the attempt no longer belongs to us
		var renewal = background.scheduleWithFixedDelay(() -> renew(state, executor, cancelled, closed), 0,
				Math.min(config.report().toMillis(), 10_000), TimeUnit.MILLISECONDS);
		try {
			StepOutcome outcome;
			try {
				if (!config.allows(assignment.spec().profile())) {
					throw new IllegalArgumentException("profile '%s' is not allowed on this machine".formatted(assignment.spec().profile()));
				}
				untilReachable(closed, () -> folder.prepare(assignment, coordinator));
				outcome = cancelled.get() ? new StepOutcome(AttemptState.CANCELLED, null, "Stopped before it started")
						: execute(assignment, state, executor, folder);
			}
			catch (RefusedException | IllegalArgumentException | IOException ex) {
				outcome = StepOutcome.failed("The step could not be prepared: " + ex.getMessage());
			}
			if (!closed.get()) {
				handIn(assignment, state, folder, outcome, closed);
			}
			LOG.info("Step {} of run {}: {}", assignment.seq(), assignment.runId(), closed.get() ? "abandoned" : outcome.state());
		}
		finally {
			renewal.cancel(false);
			cleanUp(folder);
		}
	}

	private StepOutcome execute(AssignmentResponse assignment, ClaimState state, StepExecutor executor, WorkFolder folder)
			throws IOException, InterruptedException {
		state.starting().save(stateFile);
		Files.writeString(folder.log(), "");
		return executor.execute(new StepWork(assignment.goal(), assignment.spec(), folder.files(), folder.home(),
				folder.log(), process -> {
					try {
						state.running(process).save(stateFile);
					}
					catch (IOException ex) {
						LOG.warn("The process number could not be saved: {}", ex.getMessage());
					}
				}));
	}

	/** Uploads the log and the promised outputs, then closes the attempt. Waits as long as it takes. */
	private void handIn(AssignmentResponse assignment, ClaimState state, WorkFolder folder, StepOutcome outcome,
			AtomicBoolean closed) throws IOException, InterruptedException {
		List<OutputDto> outputs = new ArrayList<>();
		Map<String, Path> contents = new LinkedHashMap<>();
		List<String> absent = new ArrayList<>();
		StepOutcome collected = outcome;
		try {
			if (Files.exists(folder.log())) {
				add(LOG_NAME, ResultKind.LOG, folder.log(), outputs, contents);
			}
			for (String name : assignment.spec().outputs()) {
				Path file = name.equals(LOG_NAME) ? null : folder.output(name);
				if (file != null) {
					add(name, kindOf(name), file, outputs, contents);
				}
				else if (!name.equals(LOG_NAME)) {
					absent.add(name);
				}
			}
		}
		catch (IOException | IllegalArgumentException ex) {
			collected = StepOutcome.failed("The results could not be read: " + ex);
		}
		StepOutcome reported = collected.state() == AttemptState.SUCCEEDED && !absent.isEmpty()
				? new StepOutcome(AttemptState.FAILED, collected.exitCode(), "The program did not create " + absent) : collected;
		try {
			untilReachable(closed, () -> {
				for (String sha : coordinator.missing(List.copyOf(contents.keySet()))) {
					coordinator.upload(sha, contents.get(sha));
				}
				coordinator.complete(state.work(), new CompleteRequest(state.claimKey(), reported.state(),
						reported.exitCode(), shorten(reported.detail()), outputs));
			});
		}
		catch (RefusedException ex) {
			LOG.warn("The result was refused: {}", ex.getMessage());
		}
	}

	/** A program may leave files that cannot be deleted. That must not stop the machine. */
	private static void cleanUp(WorkFolder folder) {
		try {
			folder.delete();
		}
		catch (IOException ex) {
			LOG.warn("A working folder could not be deleted: {}", ex.toString());
		}
	}

	private static String shorten(String text) {
		return text == null || text.length() <= 2000 ? text : text.substring(0, 2000);
	}

	private static void add(String name, ResultKind kind, Path file, List<OutputDto> outputs, Map<String, Path> contents)
			throws IOException {
		String sha = WorkFolder.hash(file);
		outputs.add(new OutputDto(name, kind, sha));
		contents.put(sha, file);
	}

	static ResultKind kindOf(String name) {
		if (name.endsWith("metrics.json")) {
			return ResultKind.METRICS;
		}
		if (name.endsWith(".patch") || name.endsWith(".diff")) {
			return ResultKind.PATCH;
		}
		return name.endsWith("summary.md") ? ResultKind.SUMMARY : ResultKind.FILE;
	}

	/** After a restart: a step that was already started is stopped and reported, not repeated. */
	private void recover() throws IOException, InterruptedException {
		ClaimState state = ClaimState.load(stateFile).orElse(null);
		if (state == null || !state.started()) {
			return; // an unstarted step is simply received again with the same key
		}
		LOG.warn("The worker was interrupted during step {} of run {}", state.work().seq(), state.work().runId());
		state.survivingProcess().ifPresent(ProcessExecutor::stopTree);
		try {
			untilReachable(new AtomicBoolean(), () -> coordinator.complete(state.work(), new CompleteRequest(state.claimKey(),
					AttemptState.FAILED, null, "The worker was restarted while the step was running", List.of())));
		}
		catch (RefusedException ex) {
			LOG.warn("The interrupted step was already closed: {}", ex.getMessage());
		}
		cleanUp(new WorkFolder(config.data(), state.work()));
		Files.deleteIfExists(stateFile);
	}

	private void renew(ClaimState state, StepExecutor executor, AtomicBoolean cancelled, AtomicBoolean closed) {
		try {
			if (coordinator.renew(state.work(), state.claimKey())) {
				cancelled.set(true);
			}
			connected();
		}
		catch (RefusedException ex) {
			closed.set(true); // a person declared this attempt as stopped, so it really has to stop
		}
		catch (UnreachableException ex) {
			disconnected(ex); // keep working
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
		if (cancelled.get() || closed.get()) {
			executor.cancel();
		}
	}

	private void report() {
		try {
			coordinator.report(probe.measure());
			connected();
		}
		catch (UnreachableException ex) {
			disconnected(ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
		catch (RuntimeException ex) {
			LOG.warn("The coordinator does not accept this machine: {}", ex.getMessage());
		}
	}

	private interface NetworkAction {

		void run() throws IOException, UnreachableException, InterruptedException;

	}

	/** Repeats the action until the coordinator answers, waiting up to 30 s between attempts. */
	private void untilReachable(AtomicBoolean closed, NetworkAction action) throws IOException, InterruptedException {
		Duration pause = config.poll();
		while (!closed.get()) {
			try {
				action.run();
				connected();
				return;
			}
			catch (UnreachableException ex) {
				disconnected(ex);
				Thread.sleep(pause);
				pause = pause.multipliedBy(2).compareTo(Duration.ofSeconds(30)) > 0 ? Duration.ofSeconds(30) : pause.multipliedBy(2);
			}
		}
	}

	private void connected() {
		if (!reachable) {
			LOG.info("Connected to the coordinator again");
		}
		reachable = true;
	}

	private void disconnected(UnreachableException ex) {
		if (reachable) {
			LOG.warn("No connection to {} ({}). Running work continues", config.server(), ex.getMessage());
		}
		reachable = false;
	}

	@Override
	public void close() {
		background.shutdownNow();
	}

	/** Entry point of {@code java -jar offload-backend.jar worker ...}. */
	public static void main(String... args) {
		WorkerConfig config;
		try {
			config = WorkerConfig.parse(args);
		}
		catch (IllegalArgumentException ex) {
			System.err.println(ex.getMessage() + "\n\n" + WorkerConfig.USAGE);
			System.exit(2);
			return;
		}
		Worker worker = new Worker(config);
		Thread main = Thread.currentThread();
		Runtime.getRuntime().addShutdownHook(new Thread(() -> {
			main.interrupt();
			try {
				main.join(10_000); // lets the running program be stopped
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		}));
		LOG.info("Machine '{}' works for workspace {} on {}", config.name(), config.workspace(), config.server());
		worker.run();
		worker.close();
	}

}
