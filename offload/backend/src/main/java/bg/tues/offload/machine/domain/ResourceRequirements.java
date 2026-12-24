package bg.tues.offload.machine.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * What one step needs from a single machine: CPU cores, RAM, VRAM on one GPU and installed
 * environments. Resources of different machines are never added up for one step
 * (engineering.md, step 3 of the algorithm).
 */
public record ResourceRequirements(BigDecimal cpu, long ramMib, long vramMib, List<String> environments) {

	public ResourceRequirements {
		Objects.requireNonNull(cpu, "cpu");
		if (cpu.signum() < 0 || ramMib < 0 || vramMib < 0) {
			throw new IllegalArgumentException("Required resources must not be negative");
		}
		// 2, 2.0 and 2.00 are the same requirement; one form keeps equals() and stored JSON stable.
		cpu = new BigDecimal(cpu.stripTrailingZeros().toPlainString());
		environments = environments == null ? List.of()
				: environments.stream().map(String::strip).filter(env -> !env.isEmpty()).distinct().toList();
	}

	/** Needs nothing; only checks that the machine is enabled and online. */
	public static ResourceRequirements none() {
		return new ResourceRequirements(BigDecimal.ZERO, 0, 0, List.of());
	}

}
