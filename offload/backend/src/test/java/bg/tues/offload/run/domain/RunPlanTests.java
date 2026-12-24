package bg.tues.offload.run.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import bg.tues.offload.machine.domain.ResourceRequirements;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RunPlanTests {

	static final StepSpec SPEC = new StepSpec("eval-v1", List.of("python", "eval.py"),
			new ResourceRequirements(new BigDecimal("2"), 4096, 0, List.of("python3")), 600, List.of(), List.of());

	static StepDraft draft(int seq, String machine, Integer... requires) {
		return new StepDraft(seq, StepKind.PROCESS, machine, Set.of(requires), SPEC);
	}

	@Test
	void examplePlanFromTheDocsIsValid() {
		RunPlan plan = new RunPlan(List.of(draft(2, "CPU-01", 1), draft(1, "GPU-02")));

		assertThat(plan.problems()).isEmpty();
		assertThat(plan.steps()).extracting(StepDraft::seq).containsExactly(1, 2);
	}

	@Test
	void reportsEveryProblemOfTheGraph() {
		RunPlan plan = new RunPlan(List.of(draft(1, "a"), draft(1, "b"), draft(2, "a", 2), draft(3, "a", 7),
				draft(4, "a", 5), draft(5, "a")));

		assertThat(plan.problems()).containsExactly(
				"step 1 appears more than once",
				"step 2 requires step 2, but may only require earlier steps",
				"step 3 requires step 7, but may only require earlier steps",
				"step 4 requires step 5, but may only require earlier steps");
		assertThat(new RunPlan(List.of()).problems()).containsExactly("a plan needs at least one step");
		assertThat(new RunPlan(List.of(draft(3, "a", 2))).problems())
				.containsExactly("step 3 requires step 2, which does not exist");
	}

	@Test
	void stepItselfRefusesForwardDependencies() {
		RunId run = new RunId(1L, UUID.randomUUID());

		assertThatThrownBy(() -> draft(2, "a", 3).toStep(run)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> draft(1, null).toStep(run)).hasMessageContaining("assigned to a machine");
	}

	@Test
	void retryMatchesTheSavedStepAndAcceptsTheMachineChosenBefore() {
		Step saved = draft(2, "CPU-01", 1).toStep(new RunId(1L, UUID.randomUUID()));

		assertThat(draft(2, "CPU-01", 1).matches(saved)).isTrue();
		assertThat(draft(2, null, 1).matches(saved)).isTrue();
		assertThat(draft(2, "GPU-02", 1).matches(saved)).isFalse();
		assertThat(draft(2, "CPU-01").matches(saved)).isFalse();
	}

	@Test
	void cpuRequirementIgnoresTrailingZeros() {
		assertThat(new ResourceRequirements(new BigDecimal("2.00"), 0, 0, List.of()))
				.isEqualTo(new ResourceRequirements(new BigDecimal("2"), 0, 0, List.of()));
	}

}
