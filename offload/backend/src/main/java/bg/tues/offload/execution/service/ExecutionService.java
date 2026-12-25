package bg.tues.offload.execution.service;

import bg.tues.offload.common.error.ConflictException;
import bg.tues.offload.common.error.NotFoundException;
import bg.tues.offload.common.error.UnprocessableException;
import bg.tues.offload.execution.ExecutionProperties;
import bg.tues.offload.machine.MachineProperties;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.service.MachineService;
import bg.tues.offload.project.service.ProjectService;
import bg.tues.offload.run.domain.Attempt;
import bg.tues.offload.run.domain.AttemptId;
import bg.tues.offload.run.domain.AttemptState;
import bg.tues.offload.run.domain.Result;
import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.RunId;
import bg.tues.offload.run.domain.Step;
import bg.tues.offload.run.domain.StepId;
import bg.tues.offload.run.repository.AttemptRepository;
import bg.tues.offload.run.repository.ResultRepository;
import bg.tues.offload.run.repository.RunRepository;
import bg.tues.offload.run.repository.StepRepository;
import bg.tues.offload.run.service.RunService;
import bg.tues.offload.workspace.service.WorkspaceService;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What machines do with approved runs: take the next step, report that they are alive and hand
 * in the result. Machines pull work, so they need no open port and can sit behind a router.
 *
 * <p>Two rules matter most. A machine that goes silent keeps its step: nothing is given to
 * another machine only because the connection is gone. And only the holder of the claim key can
 * change an attempt, so an old process can never overwrite a newer result.
 */
@Service
public class ExecutionService {

	private final RunRepository runs;
	private final StepRepository steps;
	private final AttemptRepository attempts;
	private final ResultRepository results;
	private final MachineService machines;
	private final ProjectService projects;
	private final RunService runService;
	private final WorkspaceService workspaces;
	private final Clock clock;
	private final MachineProperties machineProperties;
	private final ExecutionProperties properties;

	public ExecutionService(RunRepository runs, StepRepository steps, AttemptRepository attempts,
			ResultRepository results, MachineService machines, ProjectService projects, RunService runService,
			WorkspaceService workspaces, Clock clock, MachineProperties machineProperties,
			ExecutionProperties properties) {
		this.runs = runs;
		this.steps = steps;
		this.attempts = attempts;
		this.results = results;
		this.machines = machines;
		this.projects = projects;
		this.runService = runService;
		this.workspaces = workspaces;
		this.clock = clock;
		this.machineProperties = machineProperties;
		this.properties = properties;
	}

	/**
	 * Gives the machine its next step, or nothing if there is none it can take right now.
	 * Repeating the same claim key returns the same attempt, so a lost answer is harmless.
	 * Resources are checked again here, because choosing a machine earlier was not a reservation.
	 */
	@Transactional
	public Optional<Assignment> claim(Long ws, String actor, String machineName, UUID claimKey) {
		workspaces.requireMember(ws, actor);
		Machine machine = machines.lock(ws, machineName); // one claim per machine at a time
		Optional<Attempt> known = attempts.findByIdWsAndMachineAndClaimKey(ws, machineName, claimKey);
		if (known.isPresent()) {
			requireActive(known.get());
			return known.map(this::assignmentOf);
		}
		attempts.findByIdWsAndMachineAndState(ws, machineName, AttemptState.ACTIVE).ifPresent(active -> {
			throw new ConflictException("Machine '%s' still holds step %d of run %s".formatted(machineName,
					active.getSeq(), active.getId().getRunId()));
		});
		Instant now = clock.instant();
		for (Step step : steps.findQueue(ws, machineName)) {
			if (!machine.canAccept(step.getSpec().resources(), now, machineProperties.staleAfter())) {
				continue; // stays in the queue; a later step that fits may go first
			}
			Run run = lockRun(step.getId());
			if (run.isCancelRequested()) {
				continue; // cancelled between reading the queue and taking the lock
			}
			int number = attempts.countByIdWsAndIdRunIdAndIdSeq(ws, run.getId().getId(), step.getSeq()) + 1;
			Attempt attempt = attempts.saveAndFlush(new Attempt(new AttemptId(step.getId(), number), machineName,
					claimKey, now, now.plus(properties.lease())));
			return Optional.of(assignmentOf(attempt));
		}
		return Optional.empty();
	}

	/**
	 * "Still working." Renews the lease, also after a lost connection.
	 *
	 * @return {@code true} if the machine should stop the work, because the run was cancelled
	 */
	@Transactional
	public boolean renew(Long ws, String actor, AttemptId id, UUID claimKey) {
		workspaces.requireMember(ws, actor);
		Run run = lockRun(id);
		Attempt attempt = findHeld(id, claimKey);
		requireActive(attempt);
		attempt.renewLease(clock.instant().plus(properties.lease()));
		return run.isCancelRequested();
	}

	/**
	 * Closes the attempt. Sending the same report again is harmless; a different report for a
	 * closed attempt is refused, so the first accepted result always stays.
	 */
	@Transactional
	public Attempt complete(Long ws, String actor, AttemptId id, UUID claimKey, Completion completion) {
		workspaces.requireMember(ws, actor);
		Run run = lockRun(id);
		Attempt attempt = findHeld(id, claimKey);
		if (!attempt.isActive()) {
			if (attempt.getState() == completion.state() && sameOutputs(id, completion)) {
				return attempt;
			}
			throw new ConflictException("Attempt %d is already %s".formatted(id.getNo(), attempt.getState()));
		}
		if (completion.state() == AttemptState.CANCELLED && !run.isCancelRequested()) {
			throw new ConflictException("Nobody asked to cancel run " + id.getRunId());
		}
		requireOutputs(ws, actor, id, completion);
		attempt.finish(completion.state(), completion.exitCode(), completion.detail(), clock.instant());
		completion.outputs().forEach(output -> results.save(new Result(id, output.name(), output.kind(), output.sha())));
		return attempt;
	}

	/**
	 * A person confirms that the process on a silent machine is really gone (for example the
	 * machine was reinstalled). Only then is the slot free and a retry possible. OffLoad never
	 * decides this by itself.
	 */
	@Transactional
	public void confirmStopped(Long ws, String actor, UUID runId, int seq) {
		runs.findLocked(new RunId(ws, runId)); // before reading anything, so a late report cannot slip in between
		runService.getRun(ws, actor, runId); // 404 if it does not exist or the actor may not see it
		Attempt attempt = attempts.findByIdWsAndIdRunIdOrderByIdSeqAscIdNoAsc(ws, runId).stream()
				.filter(candidate -> candidate.getSeq() == seq && candidate.isActive()).findFirst()
				.orElseThrow(() -> new ConflictException("Step %d is not running".formatted(seq)));
		if (!attempt.isConnectionLost(clock.instant())) {
			throw new ConflictException("Machine '%s' is still reporting; cancel the run instead".formatted(attempt.getMachine()));
		}
		attempt.finish(AttemptState.EXPIRED, null, "Confirmed as stopped by " + actor, clock.instant());
	}

	@Transactional(readOnly = true)
	public boolean holdsStep(Long ws, String machineName) {
		return attempts.findByIdWsAndMachineAndState(ws, machineName, AttemptState.ACTIVE).isPresent();
	}

	/** A machine may read only the files of the step it holds, not everything in the workspace. */
	@Transactional(readOnly = true)
	public boolean needsObject(Long ws, String machineName, String sha) {
		return attempts.isNeededNow(ws, machineName, sha);
	}

	private Assignment assignmentOf(Attempt attempt) {
		AttemptId id = attempt.getId();
		StepId stepId = new StepId(new RunId(id.getWs(), id.getRunId()), id.getSeq());
		Run run = runs.findById(new RunId(id.getWs(), id.getRunId())).orElseThrow();
		Step step = steps.findById(stepId).orElseThrow();
		Set<AttemptId> winners = attempts.findByIdWsAndIdRunIdOrderByIdSeqAscIdNoAsc(id.getWs(), id.getRunId()).stream()
				.filter(other -> other.getState() == AttemptState.SUCCEEDED && step.getRequires().contains(other.getSeq()))
				.map(Attempt::getId).collect(Collectors.toSet());
		List<Result> inputs = results.findByIdWsAndIdRunIdOrderByIdSeqAscIdNoAscIdNameAsc(id.getWs(), id.getRunId())
				.stream().filter(result -> winners.contains(result.getId().getAttempt())).toList();
		return new Assignment(run, step, attempt, projects.findSnapshot(run.getSnapshot()).getFiles(), inputs);
	}

	/** A successful step must hand in every file its plan promised, and every file must be uploaded. */
	private void requireOutputs(Long ws, String actor, AttemptId id, Completion completion) {
		Set<String> names = new HashSet<>();
		completion.outputs().forEach(output -> {
			if (!names.add(output.name())) {
				throw new UnprocessableException("Result '%s' is listed twice".formatted(output.name()));
			}
		});
		if (completion.state() == AttemptState.SUCCEEDED) {
			Step step = steps.findById(new StepId(new RunId(ws, id.getRunId()), id.getSeq())).orElseThrow();
			List<String> absent = step.getSpec().outputs().stream().filter(name -> !names.contains(name)).toList();
			if (!absent.isEmpty()) {
				throw new UnprocessableException("Missing promised outputs: " + absent);
			}
		}
		List<String> missing = projects.findMissingContent(ws, actor,
				completion.outputs().stream().map(Completion.Output::sha).toList());
		if (!missing.isEmpty()) {
			throw new UnprocessableException("Upload these results first: " + missing);
		}
	}

	private boolean sameOutputs(AttemptId id, Completion completion) {
		Set<Completion.Output> stored = results
				.findByIdWsAndIdRunIdOrderByIdSeqAscIdNoAscIdNameAsc(id.getWs(), id.getRunId()).stream()
				.filter(result -> result.getId().getAttempt().equals(id))
				.map(result -> new Completion.Output(result.getName(), result.getKind(), result.getSha()))
				.collect(Collectors.toSet());
		return stored.equals(new HashSet<>(completion.outputs()));
	}

	/** A wrong claim key gets the same 404 as a missing attempt. */
	private Attempt findHeld(AttemptId id, UUID claimKey) {
		return attempts.findById(id).filter(attempt -> attempt.getClaimKey().equals(claimKey))
				.orElseThrow(() -> new NotFoundException("Attempt not found"));
	}

	private static void requireActive(Attempt attempt) {
		if (!attempt.isActive()) {
			throw new ConflictException("Attempt %d is already %s".formatted(attempt.getNo(), attempt.getState()));
		}
	}

	private Run lockRun(StepId step) {
		return runs.findLocked(new RunId(step.getWs(), step.getRunId())).orElseThrow();
	}

	private Run lockRun(AttemptId id) {
		return runs.findLocked(new RunId(id.getWs(), id.getRunId()))
				.orElseThrow(() -> new NotFoundException("Attempt not found"));
	}

}
