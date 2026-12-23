package bg.tues.offload.machine.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Machine.canAccept: the guard the schema does not provide (disabled, stale or too small machines). */
class MachineAvailabilityTests {

	private static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");
	private static final Duration STALE_AFTER = Duration.ofSeconds(30);

	private final MachineResources strong = new MachineResources(new BigDecimal("8"), 16_384,
			List.of(new GpuInfo("RTX 3060", 12_288)), List.of("java21", "cuda12"));
	private final ResourceRequirements build = new ResourceRequirements(new BigDecimal("2.5"), 4096, 8192,
			List.of("java21"));

	@Test
	void healthyMachineAcceptsAStepThatFits() {
		Machine machine = new Machine(new MachineId(1L, "desktop"), strong, NOW.minusSeconds(5));

		assertThat(machine.canAccept(build, NOW, STALE_AFTER)).isTrue();
		assertThat(machine.unmetRequirements(build, NOW, STALE_AFTER)).isEmpty();
	}

	@Test
	void disabledMachineWithZeroResourcesIsRejectedForEveryReason() {
		Machine machine = new Machine(new MachineId(1L, "old-laptop"),
				new MachineResources(BigDecimal.ZERO, 0, List.of(), List.of()), NOW);
		machine.disable();

		assertThat(machine.canAccept(build, NOW, STALE_AFTER)).isFalse();
		assertThat(machine.unmetRequirements(build, NOW, STALE_AFTER)).containsExactly(
				"machine is disabled",
				"needs 2.5 free CPU cores, has 0",
				"needs 4096 MiB free RAM, has 0",
				"needs a GPU with 8192 MiB free VRAM",
				"missing environments: java21");
	}

	@Test
	void disabledMachineIsRejectedEvenForAnEmptyStep() {
		Machine machine = new Machine(new MachineId(1L, "desktop"), strong, NOW);
		machine.disable();

		assertThat(machine.canAccept(ResourceRequirements.none(), NOW, STALE_AFTER)).isFalse();
	}

	@Test
	void machineWithoutRecentHeartbeatIsRejected() {
		Machine machine = new Machine(new MachineId(1L, "desktop"), strong, NOW.minusSeconds(31));

		assertThat(machine.unmetRequirements(build, NOW, STALE_AFTER))
				.containsExactly("no heartbeat for more than 30 s");
		assertThat(new Machine(new MachineId(1L, "edge"), strong, NOW.minusSeconds(30))
				.canAccept(build, NOW, STALE_AFTER)).isTrue();
	}

	@Test
	void vramMustFitOnOneGpu() {
		Machine twoSmallGpus = new Machine(new MachineId(1L, "rig"), new MachineResources(new BigDecimal("8"), 16_384,
				List.of(new GpuInfo("GTX 1660", 6144), new GpuInfo("GTX 1660", 6144)), List.of("java21")), NOW);

		assertThat(twoSmallGpus.unmetRequirements(build, NOW, STALE_AFTER))
				.containsExactly("needs a GPU with 8192 MiB free VRAM");
	}

	@Test
	void missingEnvironmentsAreListed() {
		Machine machine = new Machine(new MachineId(1L, "desktop"), strong, NOW);
		ResourceRequirements python = new ResourceRequirements(BigDecimal.ONE, 0, 0, List.of("python3", "java21", "node"));

		assertThat(machine.unmetRequirements(python, NOW, STALE_AFTER))
				.containsExactly("missing environments: python3, node");
	}

}
