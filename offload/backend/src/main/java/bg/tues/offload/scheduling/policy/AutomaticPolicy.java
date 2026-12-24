package bg.tues.offload.scheduling.policy;

import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.scheduling.domain.Placement;
import bg.tues.offload.scheduling.domain.SchedulingContext;
import java.util.ArrayList;
import java.util.List;

/**
 * Template method for policies that choose by themselves: first drop every machine that
 * cannot take the step (disabled, offline, too little CPU/RAM/VRAM, missing environment),
 * then let the subclass pick among the rest. Resources of several machines are never added
 * up for one step.
 */
abstract class AutomaticPolicy implements SchedulingPolicy {

	@Override
	public final Placement selectMachine(StepDraft step, List<Machine> machines, SchedulingContext context) {
		List<Machine> candidates = new ArrayList<>();
		List<String> rejections = new ArrayList<>();
		for (Machine machine : machines) {
			List<String> unmet = machine.unmetRequirements(step.spec().resources(), context.now(), context.staleAfter());
			if (unmet.isEmpty()) {
				candidates.add(machine);
			}
			else {
				rejections.add(machine.getName() + ": " + String.join(", ", unmet));
			}
		}
		if (candidates.isEmpty()) {
			String reason = machines.isEmpty() ? "the workspace has no machines"
					: "no machine can take it (" + String.join("; ", rejections) + ")";
			return Placement.impossible(step.seq(), type(), reason);
		}
		return choose(step, candidates, context);
	}

	/** Picks one of the candidates, which can all take the step. Never called with an empty list. */
	protected abstract Placement choose(StepDraft step, List<Machine> candidates, SchedulingContext context);

}
