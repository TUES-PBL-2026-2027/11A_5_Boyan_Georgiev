package bg.tues.offload.scheduling.policy;

import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.scheduling.domain.Placement;
import bg.tues.offload.scheduling.domain.PolicyType;
import bg.tues.offload.scheduling.domain.SchedulingContext;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Spreads the plan: prefers the machine with the fewest steps of this plan (a free slot),
 * then the most free CPU, then the most free RAM. The machine name breaks ties, so the same
 * input always gives the same plan.
 */
@Component
public class ResourceBasedPolicy extends AutomaticPolicy {

	@Override
	public PolicyType type() {
		return PolicyType.RESOURCE_BASED;
	}

	@Override
	protected Placement choose(StepDraft step, List<Machine> candidates, SchedulingContext context) {
		Machine best = candidates.stream().min(order(context)).orElseThrow();
		var resources = best.getResources();
		String reason = "most free resources: %s CPU, %d MiB RAM; %d earlier step(s) of this plan there"
				.formatted(resources.cpuFree().toPlainString(), resources.ramFreeMib(), context.placedSteps(best.getName()));
		return Placement.chosen(step.seq(), best.getName(), type(), reason, null);
	}

	/** Shared with {@link EstimatedTimePolicy} for its low-confidence fallback. */
	static Comparator<Machine> order(SchedulingContext context) {
		return Comparator.<Machine>comparingInt(machine -> context.placedSteps(machine.getName()))
				.thenComparing((Machine machine) -> machine.getResources().cpuFree(), Comparator.reverseOrder())
				.thenComparing((Machine machine) -> machine.getResources().ramFreeMib(), Comparator.reverseOrder())
				.thenComparing(Machine::getName);
	}

}
