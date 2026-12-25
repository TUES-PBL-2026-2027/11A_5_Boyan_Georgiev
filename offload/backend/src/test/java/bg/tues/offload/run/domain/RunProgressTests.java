package bg.tues.offload.run.domain;

import static org.assertj.core.api.Assertions.assertThat;

import bg.tues.offload.project.domain.ProjectId;
import bg.tues.offload.project.domain.SnapshotId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The plan is 1 → 2, and 3 on its own. */
class RunProgressTests {

	private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");

	private Run run;
	private Step first;
	private Step second;
	private Step third;

	@BeforeEach
	void setUp() {
		run = new Run(new RunId(1L, UUID.randomUUID()), new SnapshotId(new ProjectId(1L, "vision"), "S1"), "maria",
				UUID.randomUUID(), "goal", ResultMode.ARTIFACTS, NOW.minusSeconds(600));
		first = RunPlanTests.draft(1, "gpu").toStep(run.getId());
		second = RunPlanTests.draft(2, "cpu", 1).toStep(run.getId());
		third = RunPlanTests.draft(3, "cpu").toStep(run.getId());
	}

	@Test
	void waitsForApprovalThenForMachinesAndPrerequisites() {
		assertThat(progress().status()).isEqualTo(RunStatus.PROPOSED);

		run.approve("maria", NOW);

		assertThat(progress().status()).isEqualTo(RunStatus.QUEUED);
		assertSteps(progress(), StepStatus.QUEUED, StepStatus.WAITING, StepStatus.QUEUED);
		assertSteps(progress(done(first, AttemptState.SUCCEEDED)), StepStatus.SUCCEEDED, StepStatus.QUEUED, StepStatus.QUEUED);
	}

	@Test
	void silentMachineMeansConnectionLostNotFailed() {
		run.approve("maria", NOW);
		Attempt silent = new Attempt(new AttemptId(first.getId(), 1), "gpu", UUID.randomUUID(), NOW.minusSeconds(300),
				NOW.minusSeconds(200));

		assertThat(progress(silent).stepStatus(1)).isEqualTo(StepStatus.CONNECTION_LOST);
		assertThat(progress(silent).status()).isEqualTo(RunStatus.RUNNING);

		silent.renewLease(NOW.plusSeconds(60));
		assertThat(progress(silent).stepStatus(1)).isEqualTo(StepStatus.RUNNING);
	}

	@Test
	void failureBlocksDependentStepsButNotIndependentOnes() {
		run.approve("maria", NOW);
		Attempt failed = done(first, AttemptState.FAILED);

		assertSteps(progress(failed), StepStatus.FAILED, StepStatus.BLOCKED, StepStatus.QUEUED);
		assertThat(progress(failed).status()).isEqualTo(RunStatus.QUEUED);
		assertThat(progress(failed, done(third, AttemptState.SUCCEEDED)).status()).isEqualTo(RunStatus.FAILED);

		first.allowAnotherAttempt();
		assertThat(progress(failed).stepStatus(1)).isEqualTo(StepStatus.QUEUED);
	}

	@Test
	void cancelledOnlyWhenNothingRunsAndRealResultsAreKept() {
		run.approve("maria", NOW);
		run.requestCancel("maria", NOW);
		assertThat(progress(active(first)).status()).isEqualTo(RunStatus.CANCELLING);
		assertThat(progress(done(first, AttemptState.CANCELLED)).status()).isEqualTo(RunStatus.CANCELLED);
		assertThat(progress(done(first, AttemptState.SUCCEEDED), done(second, AttemptState.SUCCEEDED),
				done(third, AttemptState.SUCCEEDED)).status()).isEqualTo(RunStatus.COMPLETED);
	}

	private RunProgress progress(Attempt... attempts) {
		return RunProgress.of(run, List.of(first, second, third), List.of(attempts), NOW);
	}

	private static Attempt active(Step step) {
		return new Attempt(new AttemptId(step.getId(), 1), step.getMachine(), UUID.randomUUID(), NOW, NOW.plusSeconds(60));
	}

	private static Attempt done(Step step, AttemptState state) {
		Attempt attempt = active(step);
		attempt.finish(state, null, null, NOW);
		return attempt;
	}

	private static void assertSteps(RunProgress progress, StepStatus... expected) {
		assertThat(List.of(progress.stepStatus(1), progress.stepStatus(2), progress.stepStatus(3))).containsExactly(expected);
	}

}
