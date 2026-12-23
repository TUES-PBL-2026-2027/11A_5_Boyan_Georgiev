package bg.tues.offload.machine.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * What a machine reports as free right now: CPU cores (may be fractional, e.g. 3.5),
 * RAM in MiB, its GPUs and the installed environments (e.g. "java21", "cuda12").
 * Immutable value object: a new report replaces the whole snapshot of resources.
 */
public record MachineResources(BigDecimal cpuFree, long ramFreeMib, List<GpuInfo> gpus, List<String> environments) {

	public MachineResources {
		Objects.requireNonNull(cpuFree, "cpuFree");
		if (cpuFree.signum() < 0) {
			throw new IllegalArgumentException("Free CPU must not be negative");
		}
		if (ramFreeMib < 0) {
			throw new IllegalArgumentException("Free RAM must not be negative");
		}
		gpus = gpus == null ? List.of() : List.copyOf(gpus);
		environments = environments == null ? List.of()
				: environments.stream().map(String::strip).filter(env -> !env.isEmpty()).distinct().toList();
	}

}
