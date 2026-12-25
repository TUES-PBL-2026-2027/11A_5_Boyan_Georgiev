package bg.tues.offload.worker;

import bg.tues.offload.machine.domain.MachineKey;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Settings of one worker.
 *
 * @param actor        the member who runs a worker next to the coordinator; not used with a key
 * @param key          proves which machine this is when it comes over a network, or {@code null}
 * @param environments what is installed here, in addition to what is found automatically
 * @param profiles     the only profiles this machine executes, or empty for all
 * @param agentCommand the AI agent for AGENT steps, or empty if agents are not allowed here
 */
public record WorkerConfig(URI server, long workspace, String name, String actor, MachineKey key, Path data,
		List<String> environments, List<String> profiles, List<String> agentCommand, Duration poll, Duration report) {

	static final String USAGE = """
			Usage: java -jar offload-backend.jar worker --key-file=FILE [options]
			   or: java -jar offload-backend.jar worker --workspace=ID --actor=NAME [options]
			  --key-file=FILE         key of this machine, for a coordinator on another computer
			  --server=URL            coordinator, default http://localhost:8081 with a key
			                          (where offload-link listens), otherwise http://localhost:8080
			  --name=NAME             name of this machine without a key, default the host name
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
		String keyFile = values.remove("key-file");
		MachineKey key = keyFile == null ? null : readKey(Path.of(keyFile)); // the key already says who and where
		String workspace = key == null ? values.remove("workspace") : String.valueOf(key.workspace());
		String actor = key == null ? values.remove("actor") : null;
		if (key == null && (workspace == null || actor == null)) {
			throw new IllegalArgumentException("--key-file, or --workspace and --actor, are required");
		}
		WorkerConfig config = new WorkerConfig(
				URI.create(take(values, "server", key == null ? "http://localhost:8080" : "http://localhost:8081")),
				Long.parseLong(workspace), key == null ? take(values, "name", hostName()) : key.machine(), actor, key,
				Path.of(take(values, "data", System.getProperty("user.home") + "/.offload/worker")),
				list(take(values, "environments", ""), ","),
				list(take(values, "profiles", ""), ","), list(take(values, "agent", ""), " "),
				Duration.ofSeconds(2), Duration.ofSeconds(10));
		if (!values.isEmpty()) {
			throw new IllegalArgumentException("Unknown option: --" + values.keySet().iterator().next());
		}
		return config;
	}

	/** A file and not an option, because other users of the computer can see the options of a program. */
	private static MachineKey readKey(Path file) {
		try {
			return MachineKey.parse(Files.readString(file));
		}
		catch (IOException ex) {
			throw new IllegalArgumentException("The key file %s cannot be read".formatted(file), ex);
		}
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
