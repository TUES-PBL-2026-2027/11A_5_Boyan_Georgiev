package bg.tues.offload.run.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bg.tues.offload.common.error.ConflictException;
import bg.tues.offload.common.error.NotFoundException;
import bg.tues.offload.common.error.UnprocessableException;
import bg.tues.offload.machine.MachineProperties;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.MachineId;
import bg.tues.offload.machine.domain.MachineResources;
import bg.tues.offload.machine.service.MachineService;
import bg.tues.offload.project.domain.ProjectId;
import bg.tues.offload.project.domain.Snapshot;
import bg.tues.offload.project.domain.SnapshotId;
import bg.tues.offload.project.service.ProjectService;
import bg.tues.offload.run.domain.Attempt;
import bg.tues.offload.run.domain.AttemptId;
import bg.tues.offload.run.domain.AttemptState;
import bg.tues.offload.run.domain.ResultMode;
import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.RunId;
import bg.tues.offload.run.domain.RunStatus;
import bg.tues.offload.run.domain.Step;
import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.run.domain.StepKind;
import bg.tues.offload.run.domain.StepSpec;
import bg.tues.offload.run.repository.AttemptRepository;
import bg.tues.offload.run.repository.ResultRepository;
import bg.tues.offload.run.repository.RunRepository;
import bg.tues.offload.run.repository.StepRepository;
import bg.tues.offload.scheduling.domain.DurationHistory;
import bg.tues.offload.scheduling.domain.Placement;
import bg.tues.offload.scheduling.domain.PolicyType;
import bg.tues.offload.scheduling.policy.EstimatedTimePolicy;
import bg.tues.offload.scheduling.policy.ManualPolicy;
import bg.tues.offload.scheduling.policy.ResourceBasedPolicy;
import bg.tues.offload.scheduling.service.SchedulerService;
import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.domain.MemberId;
import bg.tues.offload.workspace.domain.Role;
import bg.tues.offload.workspace.service.WorkspaceService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RunServiceTests {

	private static final Long WS = 5L;
	private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");
	private static final SnapshotId S17 = new SnapshotId(new ProjectId(WS, "vision"), "S17");
	private static final StepSpec SPEC = new StepSpec("eval-v1", List.of("pytest"), null, 60, List.of(), List.of());
	private static final UUID KEY = UUID.fromString("11111111-2222-4333-8444-555555555555");

	@Mock
	private RunRepository runs;

	@Mock
	private StepRepository steps;

	@Mock
	private AttemptRepository attempts;

	@Mock
	private ResultRepository results;

	@Mock
	private ProjectService projects;

	@Mock
	private MachineService machines;

	@Mock
	private WorkspaceService workspaces;

	private RunService service;

	@BeforeEach
	void setUp() {
		Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
		DurationHistory noHistory = (ws, machine, profile, limit) -> List.of();
		SchedulerService scheduler = new SchedulerService(
				List.of(new ManualPolicy(), new ResourceBasedPolicy(), new EstimatedTimePolicy(noHistory)), machines,
				clock, new MachineProperties(Duration.ofSeconds(30), 0));
		service = new RunService(runs, steps, attempts, results, projects, scheduler, workspaces, clock);
	}

	@Test
	void createsAProposedRunWithItsSteps() {
		givenMember("maria", Role.OPERATOR);
		givenSnapshotAndMachines("GPU-02", "CPU-01");
		when(runs.save(any())).thenAnswer(call -> call.getArgument(0));
		givenStepsAreStored();

		RunCreation creation = service.createRun(WS, "maria", command(step(2, "CPU-01", 1), step(1, "GPU-02")));

		assertThat(creation.created()).isTrue();
		Run run = creation.details().run();
		assertThat(creation.details().progress().status()).isEqualTo(RunStatus.PROPOSED);
		assertThat(run.getRequestedBy()).isEqualTo("maria");
		assertThat(run.getCreatedAt()).isEqualTo(NOW);
		assertThat(creation.details().steps()).extracting(s -> s.getSeq() + "@" + s.getMachine())
				.containsExactly("1@GPU-02", "2@CPU-01");
		assertThat(creation.placements()).extracting(Placement::policy)
				.containsExactly(PolicyType.MANUAL, PolicyType.MANUAL);
	}

	@Test
	void stepsWithoutAMachineAreScheduledAndSpreadOverTheMachines() {
		givenMember("maria", Role.OPERATOR);
		givenSnapshotAndMachines("GPU-02", "CPU-01");
		when(runs.save(any())).thenAnswer(call -> call.getArgument(0));
		givenStepsAreStored();

		RunCreation creation = service.createRun(WS, "maria", command(PolicyType.RESOURCE_BASED,
				step(1, null), step(2, null), step(3, "CPU-01", 1, 2)));

		assertThat(creation.details().steps()).extracting(s -> s.getSeq() + "@" + s.getMachine())
				.containsExactly("1@CPU-01", "2@GPU-02", "3@CPU-01");
		assertThat(creation.placements()).extracting(Placement::policy)
				.containsExactly(PolicyType.RESOURCE_BASED, PolicyType.RESOURCE_BASED, PolicyType.MANUAL);
	}

	@Test
	void retryWithTheSameKeyReturnsTheSameRunAndChangedContentIsAConflict() {
		givenMember("maria", Role.OPERATOR);
		Run existing = new Run(new RunId(WS, UUID.randomUUID()), S17, "maria", KEY, "Evaluate D4",
				ResultMode.ARTIFACTS, NOW.minusSeconds(5));
		when(runs.findByIdWsAndRequestedByAndRequestKey(WS, "maria", KEY)).thenReturn(Optional.of(existing));
		when(steps.findByIdWsAndIdRunIdOrderByIdSeqAsc(WS, existing.getId().getId()))
				.thenReturn(List.of(step(1, "GPU-02").toStep(existing.getId())));

		RunCreation retry = service.createRun(WS, "maria", command(step(1, "GPU-02")));
		assertThat(retry.created()).isFalse();
		assertThat(retry.details().run()).isSameAs(existing);

		assertThatThrownBy(() -> service.createRun(WS, "maria", command(step(1, "CPU-01"))))
				.isInstanceOf(ConflictException.class);
		verify(runs, never()).save(any());
	}

	@Test
	void invalidGraphAndUnknownMachinesAreUnprocessable() {
		givenMember("maria", Role.OPERATOR);

		assertThatThrownBy(() -> service.createRun(WS, "maria", command(step(1, "GPU-02", 2), step(2, "GPU-02"))))
				.isInstanceOf(UnprocessableException.class)
				.hasMessage("Invalid plan: step 1 requires step 2, but may only require earlier steps");

		givenSnapshotAndMachines("GPU-02");
		assertThatThrownBy(() -> service.createRun(WS, "maria", command(step(1, "laptop"), step(2, null))))
				.isInstanceOf(UnprocessableException.class)
				.hasMessage("Invalid plan: step 1: machine 'laptop' is not registered");

		givenSnapshotAndMachines();
		assertThatThrownBy(() -> service.createRun(WS, "maria", command(step(1, null))))
				.isInstanceOf(UnprocessableException.class)
				.hasMessage("Invalid plan: step 1: the workspace has no machines");
		verify(runs, never()).save(any());
	}

	@Test
	void requesterApprovesOnceAndAnotherOperatorDoesNotEvenSeeTheRun() {
		Run run = givenRun("maria");
		givenMember("ivan", Role.OPERATOR);
		givenMember("maria", Role.OPERATOR);
		givenMember("admin", Role.ADMIN);

		assertThatThrownBy(() -> service.approveRun(WS, "ivan", run.getId().getId()))
				.isInstanceOf(NotFoundException.class);
		assertThat(service.approveRun(WS, "maria", run.getId().getId()).run().getApprovedBy()).isEqualTo("maria");
		assertThatThrownBy(() -> service.approveRun(WS, "admin", run.getId().getId()))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void adminCanApproveSomeoneElsesRun() {
		Run run = givenRun("maria");
		givenMember("admin", Role.ADMIN);

		RunDetails approved = service.approveRun(WS, "admin", run.getId().getId());

		assertThat(approved.run().isApproved()).isTrue();
		assertThat(approved.run().getApprovedAt()).isEqualTo(NOW);
	}

	@Test
	void operatorListsOnlyOwnRuns() {
		givenMember("maria", Role.OPERATOR);
		Run mine = new Run(new RunId(WS, UUID.randomUUID()), S17, "maria", UUID.randomUUID(), "a", ResultMode.PATCH, NOW);
		Run theirs = new Run(new RunId(WS, UUID.randomUUID()), S17, "ivan", UUID.randomUUID(), "b", ResultMode.PATCH, NOW);
		when(runs.findByIdWsOrderByCreatedAtDesc(WS)).thenReturn(List.of(mine, theirs));

		assertThat(service.listRuns(WS, "maria")).extracting(RunOverview::run).containsExactly(mine);
	}

	@Test
	void cancellingAProposalDeclinesItAndItCanNoLongerBeApproved() {
		Run run = givenRun("maria", step(1, "GPU-02"));
		givenMember("maria", Role.OPERATOR);

		assertThat(service.cancelRun(WS, "maria", run.getId().getId()).progress().status()).isEqualTo(RunStatus.CANCELLED);
		assertThatThrownBy(() -> service.approveRun(WS, "maria", run.getId().getId()))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void onlyFailedStepsOfAFailedRunGetAnotherAttempt() {
		Run run = givenRun("maria", step(1, "GPU-02"), step(2, "CPU-01"));
		givenMember("maria", Role.OPERATOR);
		service.approveRun(WS, "maria", run.getId().getId());
		assertThatThrownBy(() -> service.retryRun(WS, "maria", run.getId().getId())).isInstanceOf(ConflictException.class);

		List<Step> stored = steps.findByIdWsAndIdRunIdOrderByIdSeqAsc(WS, run.getId().getId());
		when(attempts.findByIdWsAndIdRunIdOrderByIdSeqAscIdNoAsc(WS, run.getId().getId())).thenReturn(List.of(
				finished(stored.get(0), AttemptState.SUCCEEDED), finished(stored.get(1), AttemptState.FAILED)));
		RunDetails retried = service.retryRun(WS, "maria", run.getId().getId());

		assertThat(stored).extracting(Step::getAttemptsAllowed).containsExactly(1, 2);
		assertThat(retried.progress().status()).isEqualTo(RunStatus.QUEUED);
	}

	private static Attempt finished(Step step, AttemptState state) {
		Attempt attempt = new Attempt(new AttemptId(step.getId(), 1), step.getMachine(), UUID.randomUUID(), NOW,
				NOW.plusSeconds(60));
		attempt.finish(state, 0, null, NOW.plusSeconds(5));
		return attempt;
	}

	/** The mocked repository returns the steps that were saved through it. */
	private void givenStepsAreStored() {
		List<Step> stored = new ArrayList<>();
		when(steps.saveAll(any())).thenAnswer(call -> {
			call.<Iterable<Step>>getArgument(0).forEach(stored::add);
			return stored;
		});
		when(steps.findByIdWsAndIdRunIdOrderByIdSeqAsc(eq(WS), any())).thenReturn(stored);
	}

	private Run givenRun(String requester, StepDraft... drafts) {
		Run run = new Run(new RunId(WS, UUID.randomUUID()), S17, requester, UUID.randomUUID(), "Evaluate",
				ResultMode.ARTIFACTS, NOW.minusSeconds(60));
		lenient().when(runs.findLocked(run.getId())).thenReturn(Optional.of(run));
		List<Step> stored = Arrays.stream(drafts).map(draft -> draft.toStep(run.getId())).toList();
		lenient().when(steps.findByIdWsAndIdRunIdOrderByIdSeqAsc(WS, run.getId().getId())).thenReturn(stored);
		return run;
	}

	private void givenMember(String actor, Role role) {
		lenient().when(workspaces.requireMember(WS, actor)).thenReturn(new Member(new MemberId(WS, actor), role));
	}

	private void givenSnapshotAndMachines(String... names) {
		lenient().when(projects.findSnapshot(S17)).thenReturn(new Snapshot(S17, Map.of("a.py", "a".repeat(64)), NOW));
		MachineResources none = new MachineResources(BigDecimal.ZERO, 0, List.of(), List.of());
		lenient().when(machines.findAll(WS)).thenReturn(
				Arrays.stream(names).map(name -> new Machine(new MachineId(WS, name), none, NOW)).toList());
	}

	private static StepDraft step(int seq, String machine, Integer... requires) {
		return new StepDraft(seq, StepKind.PROCESS, machine, Set.of(requires), SPEC);
	}

	private static CreateRunCommand command(StepDraft... drafts) {
		return command(null, drafts);
	}

	private static CreateRunCommand command(PolicyType policy, StepDraft... drafts) {
		return new CreateRunCommand("vision", "S17", KEY, "Evaluate D4", ResultMode.ARTIFACTS, List.of(drafts), policy);
	}

}
