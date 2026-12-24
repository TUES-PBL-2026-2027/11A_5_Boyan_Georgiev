package bg.tues.offload.scheduling.policy;

import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.scheduling.domain.Placement;
import bg.tues.offload.scheduling.domain.PolicyType;
import bg.tues.offload.scheduling.domain.SchedulingContext;
import java.util.List;

/**
 * Strategy for choosing the machine of one step. Every implementation is a Spring bean;
 * the scheduler finds them by {@link #type()}, so a new policy is a new class and no
 * existing code changes (open/closed principle).
 */
public interface SchedulingPolicy {

	PolicyType type();

	/**
	 * @param step     the step to place, in topological order
	 * @param machines all machines of the workspace
	 * @param context  time, staleness limit and earlier placements of the same plan
	 */
	Placement selectMachine(StepDraft step, List<Machine> machines, SchedulingContext context);

}
