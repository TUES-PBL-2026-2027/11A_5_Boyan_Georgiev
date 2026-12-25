package bg.tues.offload.execution.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import bg.tues.offload.TestcontainersConfiguration;
import bg.tues.offload.worker.Worker;
import bg.tues.offload.worker.WorkerConfig;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** What a machine with a key can and cannot do through its own port. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@Timeout(60)
class MachineDoorTests {

	private static final String RESOURCES = "{\"cpuFree\":4,\"ramFreeMib\":4096}";

	@LocalServerPort
	private int mainPort;

	@Autowired
	private MachinePort door;

	private final HttpClient http = HttpClient.newHttpClient();
	private long ws;
	private String code;
	private String secret;
	private String key;

	@BeforeEach
	void aTeamWithTwoMachinesAndAFileThatNoStepUses() throws Exception {
		ws = ((Number) JsonPath.read(person("POST", "", "{\"name\":\"Team\",\"kind\":\"ENTERPRISE\"}").body(), "$.id")).longValue();
		person("POST", "/projects", "{\"id\":\"p\",\"name\":\"P\"}");
		code = upload("echo hello > out.txt");
		secret = upload("salaries of " + ws);
		person("POST", "/projects/p/snapshots", "{\"id\":\"S1\",\"files\":[{\"path\":\"run.sh\",\"sha\":\"%s\"}]}".formatted(code));
		key = keyFor("gpu");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "Bearer ", "Bearer nonsense", "Bearer 1.gpu.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", "Basic Ym95YW46" })
	void withoutAKeyThereIsNoWayIn(String authorization) throws Exception {
		assertThat(send(door.number(), "GET", "/api/workspaces/" + ws, null, "X-Actor", "boyan", "Authorization", authorization)
				.statusCode()).isEqualTo(401);
	}

	@Test
	void aMachineCannotDoWhatPeopleDo() throws Exception {
		machine("PUT", "/machines/gpu/resources", RESOURCES); // a silent machine gets no plan
		String run = proposeStepFor("gpu");
		for (String get : List.of("", "/machines", "/machines/gpu", "/members", "/runs", "/runs/" + run, "/projects",
				"/projects/p/snapshots/S1", "/objects/" + code)) {
			assertThat(machine("GET", get, null).statusCode()).as(get).isEqualTo(403);
		}
		for (String post : List.of("/runs/" + run + "/approve", "/runs/" + run + "/cancel", "/runs", "/members", "/machines",
				"/machines/gpu/key", "/machines/gpu/enable", "/runs/" + run + "/steps/1/confirm-stopped", "/objects")) {
			assertThat(machine("POST", post, "{}").statusCode()).as(post).isEqualTo(403);
		}
		for (String address : List.of("/actuator/health", "/v3/api-docs", "/swagger-ui/index.html", "/api/workspaces")) {
			assertThat(send(door.number(), "GET", address, null, "Authorization", "Bearer " + key).statusCode())
					.as(address).isEqualTo(403);
		}
		assertThat(JsonPath.<String>read(person("GET", "/runs/" + run, null).body(), "$.status")).isEqualTo("PROPOSED");
	}

	@Test
	void aMachineCannotActAsAnotherOneOrInAnotherWorkspace() throws Exception {
		keyFor("cpu");
		assertThat(machine("PUT", "/machines/gpu/resources", RESOURCES).statusCode()).isEqualTo(200);
		assertThat(machine("PUT", "/machines/cpu/resources", RESOURCES).statusCode()).isEqualTo(403);
		assertThat(machine("POST", "/machines/cpu/claim", claim(UUID.randomUUID())).statusCode()).isEqualTo(403);
		for (String trick : List.of("/machines/gpu/../cpu/claim", "/machines/%63pu/claim", "/machines/gpu;x/claim", "/machines/gpu/claim/")) {
			assertThat(machine("POST", trick, claim(UUID.randomUUID())).statusCode()).as(trick).isGreaterThanOrEqualTo(400);
		}
		long other = ws;
		aTeamWithTwoMachinesAndAFileThatNoStepUses();
		assertThat(send(door.number(), "PUT", "/api/workspaces/%d/machines/gpu/resources".formatted(other), RESOURCES,
				"Authorization", "Bearer " + key).statusCode()).isEqualTo(403);
	}

	@Test
	void filesAreOpenOnlyWhileTheMachineHoldsAStepThatNeedsThem() throws Exception {
		machine("PUT", "/machines/gpu/resources", RESOURCES);
		assertThat(read(code)).isEqualTo(403);

		String run = proposeStepFor("gpu");
		person("POST", "/runs/" + run + "/approve", "");
		UUID claimKey = UUID.randomUUID();
		assertThat(machine("POST", "/machines/gpu/claim", claim(claimKey)).statusCode()).isEqualTo(200);
		assertThat(read(code)).isEqualTo(200);
		assertThat(read(secret)).isEqualTo(403);

		assertThat(machine("POST", "/runs/%s/steps/1/attempts/1/complete".formatted(run),
				"{\"claimKey\":\"%s\",\"state\":\"FAILED\",\"outputs\":[]}".formatted(claimKey)).statusCode()).isEqualTo(204);
		assertThat(read(code)).isEqualTo(403);
	}

	@Test
	void aRemovedKeyStopsWorkingAtOnce() throws Exception {
		assertThat(machine("PUT", "/machines/gpu/resources", RESOURCES).statusCode()).isEqualTo(200);
		person("DELETE", "/machines/gpu/key", null);
		assertThat(machine("PUT", "/machines/gpu/resources", RESOURCES).statusCode()).isEqualTo(401);
	}

	@Test
	void theDoorListensOnlyOnThisComputer() throws Exception {
		assertThat(door.number()).isPositive().isNotEqualTo(mainPort);
		for (NetworkInterface network : NetworkInterface.networkInterfaces().toList()) {
			for (InetAddress address : network.inetAddresses().filter(ip -> !ip.isLoopbackAddress()).toList()) {
				assertThatThrownBy(() -> new Socket(address, door.number()).close()).as(address.toString())
						.isInstanceOf(IOException.class);
			}
		}
	}

	/** The real worker with nothing but its key: files in, program, results out. */
	@Test
	@EnabledOnOs({ OS.LINUX, OS.MAC })
	void aWorkerWithAKeyFinishesAStep(@TempDir Path folder) throws Exception {
		Path file = Files.writeString(folder.resolve("machine.key"), key);
		Worker worker = new Worker(WorkerConfig.parse("--key-file=" + file, "--server=http://localhost:" + door.number(),
				"--data=" + folder.resolve("data")));
		Thread thread = Thread.ofPlatform().start(worker);
		try {
			while (JsonPath.read(person("GET", "/machines/gpu", null).body(), "$.lastSeen") == null) {
				Thread.sleep(50);
			}
			String run = proposeStepFor("gpu");
			person("POST", "/runs/" + run + "/approve", "");
			String body;
			do {
				Thread.sleep(100);
				body = person("GET", "/runs/" + run, null).body();
			}
			while (List.of("QUEUED", "RUNNING").contains(JsonPath.<String>read(body, "$.status")));

			assertThat(JsonPath.<String>read(body, "$.status")).as(body).isEqualTo("COMPLETED");
			List<String> shas = JsonPath.read(body, "$.results[?(@.name == 'out.txt')].sha");
			assertThat(person("GET", "/objects/" + shas.getFirst() + "/content", null).body()).isEqualTo("hello\n");
		}
		finally {
			thread.interrupt();
			thread.join();
			worker.close();
		}
	}

	private int read(String sha) throws Exception {
		return machine("GET", "/objects/" + sha + "/content", null).statusCode();
	}

	private static String claim(UUID claimKey) {
		return "{\"claimKey\":\"%s\"}".formatted(claimKey);
	}

	private String keyFor(String machine) throws Exception {
		return JsonPath.read(person("POST", "/machines/" + machine + "/key", "").body(), "$.key");
	}

	private String proposeStepFor(String machine) throws Exception {
		return JsonPath.read(person("POST", "/runs", """
				{"requestKey":"%s","projectId":"p","snapshotId":"S1","goal":"Test","resultMode":"ARTIFACTS","steps":[
				{"seq":1,"machine":"%s","kind":"PROCESS","requires":[],"spec":{"profile":"test","command":["sh","run.sh"],
				"timeoutSeconds":20,"inputs":[],"outputs":["out.txt"]}}]}""".formatted(UUID.randomUUID(), machine)).body(), "$.id");
	}

	private String upload(String content) throws Exception {
		String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
		person("PUT", "/objects/" + sha + "/content", content);
		return sha;
	}

	private HttpResponse<String> machine(String method, String path, String body) throws Exception {
		return send(door.number(), method, "/api/workspaces/" + ws + path, body, "Authorization", "Bearer " + key, "X-Actor", "boyan");
	}

	private HttpResponse<String> person(String method, String path, String body) throws Exception {
		String base = path.isEmpty() && method.equals("POST") ? "/api/workspaces" : "/api/workspaces/" + ws;
		HttpResponse<String> response = send(mainPort, method, base + path, body, "X-Actor", "boyan");
		assertThat(response.statusCode()).as(response.body()).isBetween(200, 299);
		return response;
	}

	private HttpResponse<String> send(int port, String method, String path, String body, String... headers) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).headers(headers)
				.header("Content-Type", method.equals("PUT") && path.contains("/objects/") ? "application/octet-stream" : "application/json")
				.method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body)).build(), BodyHandlers.ofString());
	}

}
