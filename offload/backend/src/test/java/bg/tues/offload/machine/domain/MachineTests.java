package bg.tues.offload.machine.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class MachineTests {

	private static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");

	@Test
	void newMachineIsEnabledAndSeenAtRegistration() {
		Machine machine = new Machine(new MachineId(1L, " laptop "), resources(4, 8192), NOW);

		assertThat(machine.isEnabled()).isTrue();
		assertThat(machine.getName()).isEqualTo("laptop");
		assertThat(machine.getLastSeen()).isEqualTo(NOW);
	}

	@Test
	void heartbeatReplacesResourcesAndMovesLastSeenForward() {
		Machine machine = new Machine(new MachineId(1L, "laptop"), resources(4, 8192), NOW);

		boolean applied = machine.reportResources(resources(1, 2048), NOW.plusSeconds(10));

		assertThat(applied).isTrue();
		assertThat(machine.getLastSeen()).isEqualTo(NOW.plusSeconds(10));
		assertThat(machine.getResources().ramFreeMib()).isEqualTo(2048);
	}

	@Test
	void olderHeartbeatIsIgnored() {
		Machine machine = new Machine(new MachineId(1L, "laptop"), resources(4, 8192), NOW);

		boolean applied = machine.reportResources(resources(0, 0), NOW.minusSeconds(5));

		assertThat(applied).isFalse();
		assertThat(machine.getLastSeen()).isEqualTo(NOW);
		assertThat(machine.getResources().ramFreeMib()).isEqualTo(8192);
	}

	@Test
	void disableAndEnable() {
		Machine machine = new Machine(new MachineId(1L, "laptop"), resources(4, 8192), NOW);

		machine.disable();
		assertThat(machine.isEnabled()).isFalse();
		machine.enable();
		assertThat(machine.isEnabled()).isTrue();
	}

	@Test
	void resourcesRejectNegativeValuesAndCleanEnvironments() {
		assertThatThrownBy(() -> resources(-1, 0)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> resources(1, -1)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new GpuInfo("RTX", -1)).isInstanceOf(IllegalArgumentException.class);
		assertThat(new MachineResources(BigDecimal.ONE, 0, null, List.of(" java21", "java21", "")).environments())
				.containsExactly("java21");
	}

	@Test
	void onlyTheNewestKeyWorksAndARemovedOneDoesNot() {
		Machine machine = Machine.expected(new MachineId(1L, "gpu.box"));
		assertThat(machine.hasReported()).isFalse();
		assertThat(machine.canAccept(new ResourceRequirements(BigDecimal.ZERO, 0, 0, List.of()), NOW, Duration.ofSeconds(30)))
				.isFalse();

		MachineKey first = machine.issueKey("boyan");
		MachineKey second = machine.issueKey("boyan");
		assertThat(machine.accepts(first)).isFalse();
		assertThat(machine.accepts(MachineKey.parse(second.text() + "\n"))).isTrue(); // as read from a file

		machine.removeKey();
		assertThat(machine.accepts(second)).isFalse();
	}

	@Test
	void aKeyNamesItsMachineAndNeverPrintsTheSecret() {
		MachineKey key = MachineKey.create(new MachineId(7L, "gpu.box"));

		assertThat(MachineKey.parse(key.text())).isEqualTo(key);
		assertThat(key.toString()).isEqualTo("7.gpu.box.***");
		assertThatThrownBy(() -> MachineKey.parse("7.gpu.short")).isInstanceOf(IllegalArgumentException.class)
				.hasMessageNotContaining("short");
	}

	private static MachineResources resources(int cpu, long ramMib) {
		return new MachineResources(BigDecimal.valueOf(cpu), ramMib, List.of(), List.of());
	}

}
