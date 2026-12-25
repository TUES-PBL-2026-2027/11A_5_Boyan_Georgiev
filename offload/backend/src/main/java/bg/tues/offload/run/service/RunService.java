package bg.tues.offload.run.service;

import bg.tues.offload.common.error.ConflictException;
import bg.tues.offload.common.error.NotFoundException;
import bg.tues.offload.common.error.UnprocessableException;
import bg.tues.offload.project.domain.ProjectId;
import bg.tues.offload.project.domain.Snapshot;
import bg.tues.offload.project.domain.SnapshotId;
import bg.tues.offload.project.service.ProjectService;
import bg.tues.offload.run.domain.Attempt;
import bg.tues.offload.run.domain.AttemptState;
import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.RunId;
import bg.tues.offload.run.domain.RunPlan;
import bg.tues.offload.run.domain.RunProgress;
import bg.tues.offload.run.domain.RunStatus;
import bg.tues.offload.run.domain.Step;
import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.run.domain.StepId;
import bg.tues.offload.run.domain.StepStatus;
import bg.tues.offload.run.repository.AttemptRepository;
import bg.tues.offload.run.repository.ResultRepository;
import bg.tues.offload.run.repository.RunRepository;
import bg.tues.offload.run.repository.StepRepository;
import bg.tues.offload.scheduling.service.Schedule;
import bg.tues.offload.scheduling.service.SchedulerService;
import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.service.WorkspaceService;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What people do with runs: propose, approve, cancel, retry, read. What machines do with
 * them (claim, report, finish) is in the execution module.
 */
@Service
public class RunService {

	private final RunRepository runs;
	private final StepRepository steps;
	private final AttemptRepository attempts;
	private final ResultRepository results;
	private final ProjectService projects;
	private final SchedulerService scheduler;
	private final WorkspaceService workspaces;
	private final Clock clock;

	public RunService(RunRepository runs, StepRepository steps, AttemptRepository attempts, ResultRepository results,
			ProjectService projects, SchedulerService scheduler, WorkspaceService workspaces, Clock clock) {
		this.runs = runs;
		this.steps = steps;
		this.attempts = attempts;
		this.results = results;
		this.projects = projects;
		this.scheduler = scheduler;
		this.workspaces = workspaces;
		this.clock = clock;
	}

	/**
	 * Proposes a run: validates the graph, chooses a machine for every step (SchedulingPolicy)
	 * and stores the plan unapproved. Idempotent per (workspace, requester, request key): a retry with the
	 * same content returns the existing run; the same key with different content is a conflict,
	 * because silently returning the old run would hide that the client changed its mind.
	 */
	@Transactional
	public RunCreation createRun(Long ws, String actor, CreateRunCommand command) {
		Member member = workspaces.requireMember(ws, actor);
		var existing = runs.findByIdWsAndRequestedByAndRequestKey(ws, member.getActor(), command.requestKey());
		if (existing.isPresent()) {
			RunDetails details = detailsOf(existing.get());
			if (!sameRequest(details, command)) {
				throw new ConflictException(
						"Request key %s was already used for a different run".formatted(command.requestKey()));
			}
			return new RunCreation(details, false, List.of());
		}

		RunPlan plan = new RunPlan(command.steps());
		List<String> problems = plan.problems();
		if (!problems.isEmpty()) {
			throw new UnprocessableException("Invalid plan: " + String.join("; ", problems));
		}
		Snapshot snapshot = projects.findSnapshot(new SnapshotId(new ProjectId(ws, command.projectId()), command.snapshotId()));
		Schedule schedule = scheduler.schedule(ws, plan.steps(), command.policy());
		if (!schedule.isComplete()) {
			throw new UnprocessableException("Invalid plan: " + String.join("; ", schedule.problems()));
		}
		List<StepDraft> assigned = schedule.assign(plan.steps());

		Run run = runs.save(new Run(new RunId(ws, UUID.randomUUID()), snapshot.getId(), member.getActor(),
				command.requestKey(), command.goal(), command.resultMode(), clock.instant()));
		steps.saveAll(assigned.stream().map(draft -> draft.toStep(run.getId())).toList());
		return new RunCreation(detailsOf(run), true, schedule.placements());
	}

	/**
	 * The human approval that allows execution. The requester may approve their own run;
	 * owners and admins may approve any run. This is the same rule as visibility, so another
	 * operator gets 404 and does not even learn that the run exists. A model or tool can never
	 * approve on its own: approval is a separate call made by a member.
	 */
	@Transactional
	public RunDetails approveRun(Long ws, String actor, UUID runId) {
		Member member = workspaces.requireMember(ws, actor);
		Run run = lockVisibleRun(member, runId);
		run.approve(member.getActor(), clock.instant());
		return detailsOf(run);
	}

	/**
	 * Stops a run. Waiting steps never start. A running step is told to stop at its next report,
	 * and until its machine confirms, the run is CANCELLING, not CANCELLED. Also declines a proposal.
	 */
	@Transactional
	public RunDetails cancelRun(Long ws, String actor, UUID runId) {
		Member member = workspaces.requireMember(ws, actor);
		Run run = lockVisibleRun(member, runId);
		if (progressOf(run).status() == RunStatus.COMPLETED) {
			throw new ConflictException("Run %s has already completed".formatted(runId));
		}
		run.requestCancel(member.getActor(), clock.instant());
		return detailsOf(run);
	}

	/**
	 * Lets every failed step of a failed run try once more on the same machine, with the same
	 * snapshot. Pressing the button is the human confirmation. Steps that already succeeded keep
	 * their results. To run elsewhere or on newer code, propose a new run.
	 */
	@Transactional
	public RunDetails retryRun(Long ws, String actor, UUID runId) {
		Member member = workspaces.requireMember(ws, actor);
		Run run = lockVisibleRun(member, runId);
		RunProgress progress = progressOf(run);
		if (progress.status() != RunStatus.FAILED) {
			throw new ConflictException("Only a failed run can be retried; run %s is %s".formatted(runId, progress.status()));
		}
		stepsOf(run).stream()
				.filter(step -> progress.stepStatus(step.getSeq()) == StepStatus.FAILED)
				.forEach(Step::allowAnotherAttempt);
		steps.flush();
		return detailsOf(run);
	}

	@Transactional(readOnly = true)
	public RunDetails getRun(Long ws, String actor, UUID runId) {
		Member member = workspaces.requireMember(ws, actor);
		return detailsOf(findVisibleRun(member, runId));
	}

	/** Newest first. Operators see only their own runs. */
	@Transactional(readOnly = true)
	public List<RunOverview> listRuns(Long ws, String actor) {
		Member member = workspaces.requireMember(ws, actor);
		List<Run> visible = runs.findByIdWsOrderByCreatedAtDesc(ws).stream().filter(run -> canSee(member, run)).toList();
		List<UUID> ids = visible.stream().map(run -> run.getId().getId()).toList();
		if (ids.isEmpty()) {
			return List.of();
		}
		Map<UUID, List<Step>> stepsByRun = steps.findByIdWsAndIdRunIdIn(ws, ids).stream()
				.collect(Collectors.groupingBy(step -> step.getId().getRunId()));
		Map<UUID, List<Attempt>> attemptsByRun = attempts.findByIdWsAndIdRunIdIn(ws, ids).stream()
				.collect(Collectors.groupingBy(attempt -> attempt.getId().getRunId()));
		return visible.stream()
				.map(run -> new RunOverview(run, RunProgress.of(run, stepsByRun.getOrDefault(run.getId().getId(), List.of()),
						attemptsByRun.getOrDefault(run.getId().getId(), List.of()), clock.instant())))
				.toList();
	}

	private static boolean sameRequest(RunDetails existing, CreateRunCommand command) {
		Run run = existing.run();
		List<StepDraft> drafts = new RunPlan(command.steps()).steps();
		return run.getSnapshot().getProjectId().equals(command.projectId())
				&& run.getSnapshot().getId().equals(command.snapshotId())
				&& run.getGoal().equals(command.goal() == null ? null : command.goal().strip())
				&& run.getResultMode() == command.resultMode()
				&& drafts.size() == existing.steps().size()
				&& IntStream.range(0, drafts.size()).allMatch(i -> drafts.get(i).matches(existing.steps().get(i)));
	}

	/** A run the member may not see gets the same 404 as a missing one. */
	private Run findVisibleRun(Member member, UUID runId) {
		return runs.findById(new RunId(member.getWorkspaceId(), runId))
				.filter(run -> canSee(member, run))
				.orElseThrow(() -> new NotFoundException("Run %s not found".formatted(runId)));
	}

	private static boolean canSee(Member member, Run run) {
		return member.getRole().canOverseeAllRuns() || run.getRequestedBy().equals(member.getActor());
	}

	/** The same, but locked, for every change of the run. */
	private Run lockVisibleRun(Member member, UUID runId) {
		return runs.findLocked(new RunId(member.getWorkspaceId(), runId))
				.filter(run -> canSee(member, run))
				.orElseThrow(() -> new NotFoundException("Run %s not found".formatted(runId)));
	}

	private List<Step> stepsOf(Run run) {
		return steps.findByIdWsAndIdRunIdOrderByIdSeqAsc(run.getWorkspaceId(), run.getId().getId());
	}

	private RunProgress progressOf(Run run) {
		return RunProgress.of(run, stepsOf(run),
				attempts.findByIdWsAndIdRunIdOrderByIdSeqAscIdNoAsc(run.getWorkspaceId(), run.getId().getId()), clock.instant());
	}

	private RunDetails detailsOf(Run run) {
		Long ws = run.getWorkspaceId();
		UUID runId = run.getId().getId();
		List<Step> ordered = stepsOf(run);
		List<Attempt> tried = attempts.findByIdWsAndIdRunIdOrderByIdSeqAscIdNoAsc(ws, runId);
		RunProgress progress = RunProgress.of(run, ordered, tried, clock.instant());
		boolean safeToDisconnect = run.isApproved() && !run.isCancelRequested()
				&& projects.hasAllContent(projects.findSnapshot(run.getSnapshot()));
		return new RunDetails(run, ordered, tried, results.findByIdWsAndIdRunIdOrderByIdSeqAscIdNoAscIdNameAsc(ws, runId),
				progress, stepsAhead(ordered, progress), safeToDisconnect);
	}

	/** For each queued step: the position in its machine's queue, counting the step that runs now. */
	private Map<Integer, Integer> stepsAhead(List<Step> ordered, RunProgress progress) {
		Map<Integer, Integer> ahead = new HashMap<>();
		for (Step step : ordered) {
			if (progress.stepStatus(step.getSeq()) == StepStatus.QUEUED) {
				Long ws = step.getId().getWs();
				List<StepId> queue = steps.findQueue(ws, step.getMachine()).stream().map(Step::getId).toList();
				boolean busy = attempts.findByIdWsAndMachineAndState(ws, step.getMachine(), AttemptState.ACTIVE).isPresent();
				ahead.put(step.getSeq(), Math.max(0, queue.indexOf(step.getId())) + (busy ? 1 : 0));
			}
		}
		return ahead;
	}

}
