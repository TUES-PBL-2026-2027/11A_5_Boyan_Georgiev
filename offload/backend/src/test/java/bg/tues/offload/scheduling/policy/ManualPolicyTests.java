package bg.tues.offload.scheduling.policy;

import static bg.tues.offload.scheduling.policy.PolicyTestData.NOW;
import static bg.tues.offload.scheduling.policy.PolicyTestData.WS;
import static bg.tues.offload.scheduling.policy.PolicyTestData.context;
import static bg.tues.offload.scheduling.policy.PolicyTestData.machine;
import static bg.tues.offload.scheduling.policy.PolicyTestData.step;
import static org.assertj.core.api.Assertions.assertThat;

import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.scheduling.domain.SchedulingContext;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class ManualPolicyTests {

	private final ManualPolicy policy = new ManualPolicy();

	@Test
	void keepsTheUsersChoiceWhenTheMachineCanTakeTheStep() {
		List<Machine> machines = List.of(machine("desktop", 8, 32768, 0), machine("gpu", 4, 8192, 12288));

		assertThat(policy.selectMachine(step(1, "gpu", 2, 1024, 8192), machines, context()).machine()).isEqualTo("gpu");
	}

	@Test
	void reChecksEveryConstraintOfTheChosenMachine() {
		Machine gpu = machine("gpu", 4, 8192, 12288);
		gpu.disable();

		assertThat(policy.selectMachine(step(1, "gpu", 2, 1024, 16384), List.of(gpu), context()).reason())
				.isEqualTo("machine 'gpu' cannot take it: machine is disabled, needs a GPU with 16384 MiB free VRAM");
		assertThat(policy.selectMachine(step(1, "laptop", 1, 1, 0), List.of(gpu), context()).reason())
				.isEqualTo("machine 'laptop' is not registered");
	}

	@Test
	void offlineMachineIsRejected() {
		SchedulingContext later = new SchedulingContext(WS, NOW.plusSeconds(120), Duration.ofSeconds(30));

		assertThat(policy.selectMachine(step(1, "desktop", 1, 1, 0), List.of(machine("desktop", 8, 1024, 0)), later)
				.isPossible()).isFalse();
	}

}
