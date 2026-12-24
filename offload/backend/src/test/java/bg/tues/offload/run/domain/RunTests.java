package bg.tues.offload.run.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import bg.tues.offload.project.domain.ProjectId;
import bg.tues.offload.project.domain.SnapshotId;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RunTests {

	private static final Instant CREATED = Instant.parse("2026-12-25T10:00:00Z");
	private static final SnapshotId SNAPSHOT = new SnapshotId(new ProjectId(1L, "vision"), "S17");

	private static Run newRun() {
		return new Run(new RunId(1L, UUID.randomUUID()), SNAPSHOT, "maria", UUID.randomUUID(), "Evaluate D4",
				ResultMode.ARTIFACTS, CREATED);
	}

	@Test
	void startsAsAProposalAndIsApprovedExactlyOnce() {
		Run run = newRun();
		assertThat(run.getStatus()).isEqualTo(RunStatus.PROPOSED);

		run.approve("boyan", CREATED.plusSeconds(30));

		assertThat(run.getStatus()).isEqualTo(RunStatus.APPROVED);
		assertThat(run.getApprovedBy()).isEqualTo("boyan");
		assertThatThrownBy(() -> run.approve("maria", CREATED.plusSeconds(60)))
				.isInstanceOf(IllegalStateException.class);
		assertThat(run.getApprovedBy()).isEqualTo("boyan");
	}

	@Test
	void cannotUseASnapshotOfAnotherWorkspace() {
		SnapshotId foreign = new SnapshotId(new ProjectId(2L, "vision"), "S17");

		assertThatThrownBy(() -> new Run(new RunId(1L, UUID.randomUUID()), foreign, "maria", UUID.randomUUID(),
				"Evaluate", ResultMode.PATCH, CREATED)).isInstanceOf(IllegalArgumentException.class);
	}

}
