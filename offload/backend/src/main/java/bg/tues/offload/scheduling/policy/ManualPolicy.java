package bg.tues.offload.scheduling.policy;

import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.scheduling.domain.Placement;
import bg.tues.offload.scheduling.domain.PolicyType;
import bg.tues.offload.scheduling.domain.SchedulingContext;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The user chose the machine. OffLoad does not second-guess the choice, but checks every
 * constraint again (engineering.md: "for manual selection re-check all constraints"), so a
 * manual plan cannot send work to a disabled, offline or too small machine.
 */
@Component
public class ManualPolicy implements SchedulingPolicy {

	@Override
	public PolicyType type() {
		return PolicyType.MANUAL;
	}

	@Override
	public Placement selectMachine(StepDraft step, List<Machine> machines, SchedulingContext context) {
		if (step.machine() == null) {
			return Placement.impossible(step.seq(), type(), "no machine was chosen");
		}
		Optional<Machine> chosen = machines.stream().filter(m -> m.getName().equals(step.machine())).findFirst();
		if (chosen.isEmpty()) {
			return Placement.impossible(step.seq(), type(), "machine '%s' is not registered".formatted(step.machine()));
		}
		List<String> unmet = chosen.get().unmetRequirements(step.spec().resources(), context.now(), context.staleAfter());
		if (!unmet.isEmpty()) {
			return Placement.impossible(step.seq(), type(),
					"machine '%s' cannot take it: %s".formatted(step.machine(), String.join(", ", unmet)));
		}
		return Placement.chosen(step.seq(), step.machine(), type(), "chosen by the user", null);
	}

}
