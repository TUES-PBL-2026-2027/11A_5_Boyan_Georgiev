package bg.tues.offload.worker;

import com.sun.management.OperatingSystemMXBean;
import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Measures what is free on this machine right now. Nothing is guessed: no nvidia-smi means no GPU. */
class ResourceProbe {

	/** Programs worth reporting as an environment, if they are installed. */
	private static final List<String> KNOWN_TOOLS = List.of("python3", "java", "node", "gcc", "make", "cargo", "go",
			"docker", "podman", "git");

	/** Same shape as the coordinator's ResourcesRequest. */
	record Resources(BigDecimal cpuFree, long ramFreeMib, List<Gpu> gpus, List<String> environments) {
	}

	record Gpu(String model, long vramFreeMib) {
	}

	private final OperatingSystemMXBean system = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
	private final List<String> environments;

	ResourceProbe(WorkerConfig config) {
		Set<String> found = new LinkedHashSet<>(config.environments());
		KNOWN_TOOLS.stream().filter(ResourceProbe::isInstalled).forEach(found::add);
		if (!config.agentCommand().isEmpty()) {
			found.add("agent");
		}
		environments = List.copyOf(found);
	}

	Resources measure() {
		double load = Math.max(0, system.getCpuLoad()); // negative means "not known yet"
		BigDecimal cpu = BigDecimal.valueOf(system.getAvailableProcessors() * (1 - load)).setScale(1, RoundingMode.DOWN);
		return new Resources(cpu, freeRamMib(), gpus(), environments);
	}

	/** On Linux memory used as disk cache counts as free, because programs can have it. */
	private long freeRamMib() {
		try {
			return Files.readAllLines(Path.of("/proc/meminfo")).stream().filter(line -> line.startsWith("MemAvailable:"))
					.mapToLong(line -> Long.parseLong(line.replaceAll("\\D", "")) / 1024).findFirst().orElseThrow();
		}
		catch (IOException | RuntimeException ex) {
			return system.getFreeMemorySize() / (1024 * 1024);
		}
	}

	private static List<Gpu> gpus() {
		try {
			Process process = new ProcessBuilder("nvidia-smi", "--query-gpu=name,memory.free",
					"--format=csv,noheader,nounits").redirectErrorStream(true).start();
			if (!process.waitFor(5, TimeUnit.SECONDS)) {
				process.destroyForcibly();
				return List.of();
			}
			return process.exitValue() == 0 ? parseGpus(new String(process.getInputStream().readAllBytes())) : List.of();
		}
		catch (IOException ex) {
			return List.of(); // nvidia-smi is not installed
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return List.of();
		}
	}

	/** Lines such as "NVIDIA GeForce RTX 4090, 22528". */
	static List<Gpu> parseGpus(String output) {
		List<Gpu> gpus = new ArrayList<>();
		for (String line : output.lines().toList()) {
			int comma = line.lastIndexOf(',');
			if (comma > 0 && line.substring(comma + 1).strip().matches("\\d+")) {
				gpus.add(new Gpu(line.substring(0, comma).strip(), Long.parseLong(line.substring(comma + 1).strip())));
			}
		}
		return gpus;
	}

	private static boolean isInstalled(String tool) {
		String path = Objects.requireNonNullElse(System.getenv("PATH"), "");
		return Arrays.stream(path.split(File.pathSeparator)).filter(folder -> !folder.isBlank())
				.anyMatch(folder -> Files.isExecutable(Path.of(folder, tool)) || Files.isExecutable(Path.of(folder, tool + ".exe")));
	}

}
