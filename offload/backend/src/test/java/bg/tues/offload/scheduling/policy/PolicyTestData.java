package bg.tues.offload.scheduling.policy;

import bg.tues.offload.machine.domain.GpuInfo;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.MachineId;
import bg.tues.offload.machine.domain.MachineResources;
import bg.tues.offload.machine.domain.ResourceRequirements;
import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.run.domain.StepKind;
import bg.tues.offload.run.domain.StepSpec;
import bg.tues.offload.scheduling.domain.SchedulingContext;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/** Machines and steps shared by the policy tests. */
final class PolicyTestData {

	static final Long WS = 7L;
	static final Instant NOW = Instant.parse("2026-12-25T15:00:00Z");

	private PolicyTestData() {
	}

	static Machine machine(String name, int cpu, long ramMib, long vramMib) {
		List<GpuInfo> gpus = vramMib > 0 ? List.of(new GpuInfo("GPU", vramMib)) : List.of();
		return new Machine(new MachineId(WS, name),
				new MachineResources(BigDecimal.valueOf(cpu), ramMib, gpus, List.of("python3")), NOW.minusSeconds(5));
	}

	static StepDraft step(int seq, String machine, int cpu, long ramMib, long vramMib) {
		StepSpec spec = new StepSpec("eval-v1", List.of(),
				new ResourceRequirements(BigDecimal.valueOf(cpu), ramMib, vramMib, List.of("python3")), 600,
				List.of(), List.of());
		return new StepDraft(seq, StepKind.PROCESS, machine, Set.of(), spec);
	}

	static SchedulingContext context() {
		return new SchedulingContext(WS, NOW, Duration.ofSeconds(30));
	}

}
