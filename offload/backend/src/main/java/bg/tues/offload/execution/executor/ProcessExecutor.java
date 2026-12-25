package bg.tues.offload.execution.executor;

import bg.tues.offload.run.domain.AttemptState;
import bg.tues.offload.run.domain.StepKind;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Runs a program as an operating-system process in its own folder, with a minimal environment
 * and a time limit. This separates steps from each other, but it is not a sandbox: the program
 * still has the rights of the user who started the worker. Only approve plans you trust.
 */
public class ProcessExecutor implements StepExecutor {

	private static final List<String> INHERITED = List.of("PATH", "LANG", "LC_ALL", "TEMP", "TMP", "TMPDIR",
			"SYSTEMROOT", "SYSTEMDRIVE", "COMSPEC", "PATHEXT");
	private static final Duration GRACE = Duration.ofSeconds(3);

	private volatile Process running;
	private volatile boolean cancelRequested;

	@Override
	public StepKind kind() {
		return StepKind.PROCESS;
	}

	@Override
	public StepOutcome execute(StepWork work) throws IOException, InterruptedException {
		if (work.spec().command().isEmpty()) {
			return StepOutcome.failed("The step has no command");
		}
		return run(work.spec().command(), homeAt(work.home().toString()), work);
	}

	/** The home folder has a different name on Windows; setting both is harmless everywhere. */
	static Map<String, String> homeAt(String folder) {
		return Map.of("HOME", folder, "USERPROFILE", folder);
	}

	/** Shared with {@link AgentExecutor}, which builds a different command. */
	StepOutcome run(List<String> command, Map<String, String> environment, StepWork work)
			throws IOException, InterruptedException {
		cancelRequested = false;
		ProcessBuilder builder = new ProcessBuilder(command).directory(work.directory().toFile())
				.redirectErrorStream(true).redirectOutput(work.log().toFile());
		Map<String, String> variables = builder.environment();
		// Tokens and passwords of the owner are not passed on. Windows spells names as it likes ("Path").
		variables.keySet().removeIf(name -> !INHERITED.contains(name.toUpperCase(Locale.ROOT)));
		variables.putAll(environment);
		Process process;
		try {
			process = builder.start();
		}
		catch (IOException ex) {
			return StepOutcome.failed("Cannot start '%s': %s".formatted(command.getFirst(), ex.getMessage()));
		}
		running = process;
		try {
			work.onStart().accept(process.toHandle());
			process.getOutputStream().close(); // nobody will type an answer
			boolean ended = waitFor(process, Duration.ofSeconds(work.spec().timeoutSeconds()));
			if (cancelRequested) {
				stop(process);
				return new StepOutcome(AttemptState.CANCELLED, null, "Stopped on request");
			}
			if (!ended) {
				stop(process);
				return StepOutcome.failed("Stopped after the time limit of %d s".formatted(work.spec().timeoutSeconds()));
			}
			int code = process.exitValue();
			return code == 0 ? new StepOutcome(AttemptState.SUCCEEDED, 0, null)
					: new StepOutcome(AttemptState.FAILED, code, "The program ended with exit code " + code);
		}
		finally {
			stop(process); // also when this thread is interrupted
			running = null;
		}
	}

	@Override
	public void cancel() {
		if (running != null) {
			cancelRequested = true;
		}
	}

	private boolean waitFor(Process process, Duration limit) throws InterruptedException {
		long deadline = System.nanoTime() + limit.toNanos();
		while (System.nanoTime() < deadline && !cancelRequested) {
			if (process.waitFor(200, TimeUnit.MILLISECONDS)) {
				return true;
			}
		}
		return false;
	}

	/** First politely, then by force, together with everything the program started. */
	private static void stop(Process process) {
		stopTree(process.toHandle());
	}

	public static void stopTree(ProcessHandle root) {
		List<ProcessHandle> tree = Stream.concat(root.descendants(), Stream.of(root)).filter(ProcessHandle::isAlive).toList();
		tree.forEach(ProcessHandle::destroy);
		long deadline = System.nanoTime() + GRACE.toNanos();
		while (tree.stream().anyMatch(ProcessHandle::isAlive) && System.nanoTime() < deadline) {
			try {
				Thread.sleep(50);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				break;
			}
		}
		tree.stream().filter(ProcessHandle::isAlive).forEach(ProcessHandle::destroyForcibly);
	}

}
