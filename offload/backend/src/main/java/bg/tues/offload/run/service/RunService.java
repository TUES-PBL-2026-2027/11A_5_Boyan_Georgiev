package bg.tues.offload.run.service;

import bg.tues.offload.common.error.ConflictException;
import bg.tues.offload.common.error.NotFoundException;
import bg.tues.offload.common.error.UnprocessableException;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.service.MachineService;
import bg.tues.offload.project.domain.ProjectId;
import bg.tues.offload.project.domain.Snapshot;
import bg.tues.offload.project.domain.SnapshotId;
import bg.tues.offload.project.service.ProjectService;
import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.RunId;
import bg.tues.offload.run.domain.RunPlan;
import bg.tues.offload.run.domain.Step;
import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.run.repository.RunRepository;
import bg.tues.offload.run.repository.StepRepository;
import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.service.WorkspaceService;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases for runs: propose (create), approve, read. Cancel and retry come with the
 * execution engine, because they act on attempts.
 */
@Service
public class RunService {

	private final RunRepository runs;
	private final StepRepository steps;
	private final ProjectService projects;
	private final MachineService machines;
	private final WorkspaceService workspaces;
	private final Clock clock;

	public RunService(RunRepository runs, StepRepository steps, ProjectService projects, MachineService machines,
			WorkspaceService workspaces, Clock clock) {
		this.runs = runs;
		this.steps = steps;
		this.projects = projects;
		this.machines = machines;
		this.workspaces = workspaces;
		this.clock = clock;
	}

	/**
	 * Proposes a run. Idempotent per (workspace, requester, request key): a retry with the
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
			return new RunCreation(details, false);
		}

		RunPlan plan = new RunPlan(command.steps());
		List<String> problems = plan.problems();
		if (!problems.isEmpty()) {
			throw new UnprocessableException("Invalid plan: " + String.join("; ", problems));
		}
		Snapshot snapshot = projects.findSnapshot(new SnapshotId(new ProjectId(ws, command.projectId()), command.snapshotId()));
		List<StepDraft> assigned = assignMachines(ws, plan);

		Run run = runs.save(new Run(new RunId(ws, UUID.randomUUID()), snapshot.getId(), member.getActor(),
				command.requestKey(), command.goal(), command.resultMode(), clock.instant()));
		List<Step> saved = assigned.stream().map(draft -> steps.save(draft.toStep(run.getId()))).toList();
		return new RunCreation(new RunDetails(run, saved), true);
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
		Run run = findVisibleRun(member, runId);
		run.approve(member.getActor(), clock.instant());
		return detailsOf(run);
	}

	@Transactional(readOnly = true)
	public RunDetails getRun(Long ws, String actor, UUID runId) {
		Member member = workspaces.requireMember(ws, actor);
		return detailsOf(findVisibleRun(member, runId));
	}

	/** Newest first. Operators see only their own runs. */
	@Transactional(readOnly = true)
	public List<Run> listRuns(Long ws, String actor) {
		Member member = workspaces.requireMember(ws, actor);
		return runs.findByIdWsOrderByCreatedAtDesc(ws).stream()
				.filter(run -> canSee(member, run))
				.toList();
	}

	/**
	 * Every step must name a registered machine of the workspace. Automatic selection
	 * (SchedulingPolicy) for steps without a machine is the next module.
	 */
	private List<StepDraft> assignMachines(Long ws, RunPlan plan) {
		Set<String> registered = machines.findAll(ws).stream().map(Machine::getName).collect(Collectors.toSet());
		List<String> problems = new ArrayList<>();
		for (StepDraft step : plan.steps()) {
			if (step.machine() == null) {
				problems.add("step %d has no machine".formatted(step.seq()));
			}
			else if (!registered.contains(step.machine())) {
				problems.add("step %d: machine '%s' is not registered".formatted(step.seq(), step.machine()));
			}
		}
		if (!problems.isEmpty()) {
			throw new UnprocessableException("Invalid plan: " + String.join("; ", problems));
		}
		return plan.steps();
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

	private RunDetails detailsOf(Run run) {
		return new RunDetails(run, steps.findByIdWsAndIdRunIdOrderByIdSeqAsc(run.getWorkspaceId(), run.getId().getId()));
	}

}
