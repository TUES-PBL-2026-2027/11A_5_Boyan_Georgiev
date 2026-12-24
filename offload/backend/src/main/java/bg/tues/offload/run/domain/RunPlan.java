package bg.tues.offload.run.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The step graph of a run. It is valid when the steps have unique positive numbers and
 * every dependency points to an existing, earlier step (engineering.md, algorithm step 5:
 * topological order). Because a step can only depend on smaller numbers, a cycle is impossible.
 */
public record RunPlan(List<StepDraft> steps) {

	/** A guard against accidental huge plans; a real plan in the pilot has a handful of steps. */
	public static final int MAX_STEPS = 200;

	public RunPlan {
		steps = steps == null ? List.of()
				: steps.stream().sorted(Comparator.comparingInt(StepDraft::seq)).toList();
	}

	/** Every problem in the graph, so the user can fix them all at once. Empty means valid. */
	public List<String> problems() {
		List<String> problems = new ArrayList<>();
		if (steps.isEmpty()) {
			problems.add("a plan needs at least one step");
		}
		if (steps.size() > MAX_STEPS) {
			problems.add("a plan can have at most %d steps".formatted(MAX_STEPS));
		}
		Set<Integer> seen = new HashSet<>();
		for (StepDraft step : steps) {
			if (step.seq() <= 0) {
				problems.add("step %d: numbers start at 1".formatted(step.seq()));
			}
			if (!seen.add(step.seq())) {
				problems.add("step %d appears more than once".formatted(step.seq()));
			}
		}
		for (StepDraft step : steps) {
			step.requires().stream().sorted().forEach(required -> {
				if (required >= step.seq()) {
					problems.add("step %d requires step %d, but may only require earlier steps"
							.formatted(step.seq(), required));
				}
				else if (!seen.contains(required)) {
					problems.add("step %d requires step %d, which does not exist".formatted(step.seq(), required));
				}
			});
		}
		return problems;
	}

	public boolean isValid() {
		return problems().isEmpty();
	}

}
