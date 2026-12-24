package bg.tues.offload.scheduling.policy;

import static bg.tues.offload.scheduling.policy.PolicyTestData.context;
import static bg.tues.offload.scheduling.policy.PolicyTestData.machine;
import static bg.tues.offload.scheduling.policy.PolicyTestData.step;
import static org.assertj.core.api.Assertions.assertThat;

import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.scheduling.domain.Placement;
import bg.tues.offload.scheduling.domain.SchedulingContext;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResourceBasedPolicyTests {

	private final ResourceBasedPolicy policy = new ResourceBasedPolicy();

	@Test
	void choosesTheMachineWithTheMostFreeResourcesThatFits() {
		List<Machine> machines = List.of(machine("laptop", 2, 8192, 0), machine("desktop", 8, 32768, 0),
				machine("gpu", 16, 65536, 24576));
		machines.get(2).disable();

		Placement placement = policy.selectMachine(step(1, null, 4, 4096, 0), machines, context());

		assertThat(placement.machine()).isEqualTo("desktop");
		assertThat(placement.reason()).startsWith("most free resources: 8 CPU");
	}

	@Test
	void spreadsStepsOfOnePlanOverFreeMachines() {
		List<Machine> machines = List.of(machine("desktop", 8, 32768, 0), machine("laptop", 4, 8192, 0));
		SchedulingContext context = context();
		context.recordPlacement("desktop", Duration.ofMinutes(10));

		assertThat(policy.selectMachine(step(2, null, 2, 1024, 0), machines, context).machine()).isEqualTo("laptop");
	}

	@Test
	void explainsWhyNoMachineFitsAndNeverAddsMachinesUp() {
		List<Machine> machines = List.of(machine("a", 4, 8192, 0), machine("b", 4, 8192, 0));

		Placement placement = policy.selectMachine(step(1, null, 6, 1024, 0), machines, context());

		assertThat(placement.isPossible()).isFalse();
		assertThat(placement.reason()).isEqualTo(
				"no machine can take it (a: needs 6 free CPU cores, has 4; b: needs 6 free CPU cores, has 4)");
		assertThat(policy.selectMachine(step(1, null, 1, 1, 0), List.of(), context()).reason())
				.isEqualTo("the workspace has no machines");
	}

	@Test
	void tieIsBrokenByNameSoPlansAreRepeatable() {
		List<Machine> machines = List.of(machine("zeta", 4, 4096, 0), machine("alpha", 4, 4096, 0));

		assertThat(policy.selectMachine(step(1, null, 1, 1, 0), machines, context()).machine()).isEqualTo("alpha");
	}

}
