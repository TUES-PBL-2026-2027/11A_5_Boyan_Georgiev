package bg.tues.offload.worker;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Settings of one worker.
 *
 * @param environments what is installed here, in addition to what is found automatically
 * @param profiles     the only profiles this machine executes, or empty for all
 * @param agentCommand the AI agent for AGENT steps, or empty if agents are not allowed here
 */
public record WorkerConfig(URI server, long workspace, String name, String actor, Path data,
		List<String> environments, List<String> profiles, List<String> agentCommand, Duration poll, Duration report) {

	static final String USAGE = """
			Usage: java -jar offload-backend.jar worker --workspace=ID --actor=NAME [options]
			  --server=URL            coordinator, default http://localhost:8080
			  --name=NAME             name of this machine, default the host name
			  --data=FOLDER           cache and working folders, default ~/.offload/worker
			  --environments=a,b      extra environments, e.g. cuda12
			  --profiles=a,b          execute only these profiles, default all
			  --agent="claude -p"     command for AI agent steps; without it they are refused""";

	public static WorkerConfig parse(String... args) {
		Map<String, String> values = new HashMap<>();
		for (String arg : args) {
			String[] parts = arg.split("=", 2);
			if (!arg.startsWith("--") || parts.length != 2) {
				throw new IllegalArgumentException("Cannot understand '%s'".formatted(arg));
			}
			values.put(parts[0].substring(2), parts[1]);
		}
		String workspace = values.remove("workspace");
		String actor = values.remove("actor");
		if (workspace == null || actor == null) {
			throw new IllegalArgumentException("--workspace and --actor are required");
		}
		WorkerConfig config = new WorkerConfig(URI.create(take(values, "server", "http://localhost:8080")),
				Long.parseLong(workspace), take(values, "name", hostName()), actor,
				Path.of(take(values, "data", System.getProperty("user.home") + "/.offload/worker")),
				list(take(values, "environments", ""), ","),
				list(take(values, "profiles", ""), ","), list(take(values, "agent", ""), " "),
				Duration.ofSeconds(2), Duration.ofSeconds(10));
		if (!values.isEmpty()) {
			throw new IllegalArgumentException("Unknown option: --" + values.keySet().iterator().next());
		}
		return config;
	}

	/** The owner of the machine has the last word, also over an approved plan. */
	boolean allows(String profile) {
		return profiles.isEmpty() || profiles.contains(profile);
	}

	private static String take(Map<String, String> values, String key, String fallback) {
		String value = values.remove(key);
		return value == null || value.isBlank() ? fallback : value.strip();
	}

	private static List<String> list(String text, String separator) {
		return Arrays.stream(text.split(separator)).map(String::strip).filter(item -> !item.isEmpty()).toList();
	}

	private static String hostName() {
		try {
			return InetAddress.getLocalHost().getHostName().replaceAll("[^A-Za-z0-9._-]", "-");
		}
		catch (UnknownHostException ex) {
			return "machine";
		}
	}

}
