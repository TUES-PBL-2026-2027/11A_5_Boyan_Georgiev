package bg.tues.offload.worker;

import static org.assertj.core.api.Assertions.assertThat;

import bg.tues.offload.TestcontainersConfiguration;
import bg.tues.offload.execution.executor.ProcessExecutor;
import bg.tues.offload.execution.executor.StepExecutor;
import bg.tues.offload.execution.executor.StepOutcome;
import bg.tues.offload.execution.executor.StepWork;
import bg.tues.offload.run.domain.StepKind;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** The whole path with nothing simulated between: worker, HTTP, coordinator, PostgreSQL, real programs. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@EnabledOnOs({ OS.LINUX, OS.MAC })
@Timeout(60)
class WorkerEndToEndTests {

	@LocalServerPort
	private int port;

	@TempDir
	private Path temp;

	private final HttpClient http = HttpClient.newHttpClient();
	private final List<Thread> threads = new ArrayList<>();
	private final List<Worker> workers = new ArrayList<>();
	private String base;
	private long ws;

	@BeforeEach
	void setUp() throws Exception {
		base = "http://localhost:" + port + "/api/workspaces";
		ws = ((Number) JsonPath.read(post("", "{\"name\":\"Team\",\"kind\":\"ENTERPRISE\"}"), "$.id")).longValue();
		base += "/" + ws;
		post("/projects", "{\"id\":\"p\",\"name\":\"P\"}");
		String content = "6 7\n";
		String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
		call(HttpRequest.newBuilder(URI.create(base + "/objects/" + sha + "/content"))
				.header("Content-Type", "application/octet-stream").PUT(BodyPublishers.ofString(content)));
		post("/projects/p/snapshots", "{\"id\":\"S1\",\"files\":[{\"path\":\"data/numbers.txt\",\"sha\":\"%s\"}]}".formatted(sha));
	}

	@AfterEach
	void stopWorkers() throws Exception {
		for (Thread thread : threads) {
			thread.interrupt();
			thread.join(Duration.ofSeconds(10));
		}
		workers.forEach(Worker::close);
	}

	@Test
	void twoMachinesFinishARunAndPassTheResultOn() throws Exception {
		start("one", new ProcessExecutor());
		start("two", new ProcessExecutor());
		String run = approve("""
				{"seq":1,"machine":"one","kind":"PROCESS","requires":[],"spec":{"profile":"test","command":["sh","-c",
				"read a b < data/numbers.txt; echo $((a*b)) > product.txt; echo done"],"timeoutSeconds":20,
				"inputs":[],"outputs":["product.txt"]}},
				{"seq":2,"machine":"two","kind":"PROCESS","requires":[1],"spec":{"profile":"test","command":["sh","-c",
				"cat inputs/1/product.txt"],"timeoutSeconds":20,"inputs":[],"outputs":[]}}""");

		String finished = await(run, "COMPLETED");
		assertThat(JsonPath.<List<String>>read(finished, "$.results[*].name")).containsExactly("log.txt", "product.txt", "log.txt");
		assertThat(log(finished, 1)).isEqualTo("done\n");
		assertThat(log(finished, 2)).isEqualTo("42\n");
		assertThat(temp.resolve("one/attempts")).isEmptyDirectory();
	}

	@Test
	void aFailureReturnsTheLogAndAMissingOutputIsAFailure() throws Exception {
		start("one", new ProcessExecutor());
		String failed = await(approve(step("echo broken; exit 5", "")), "FAILED");
		assertThat(JsonPath.<Integer>read(failed, "$.steps[0].attempts[0].exitCode")).isEqualTo(5);
		assertThat(log(failed, 1)).isEqualTo("broken\n");

		String incomplete = await(approve(step("true", "\"model.bin\"")), "FAILED");
		assertThat(JsonPath.<String>read(incomplete, "$.steps[0].attempts[0].detail")).contains("model.bin");
	}

	@Test
	void cancelStopsTheRunningProgram() throws Exception {
		start("one", new ProcessExecutor());
		String run = approve(step("sleep 60", ""));
		await(run, "RUNNING");
		post("/runs/" + run + "/cancel", "");

		await(run, "CANCELLED");
	}

	/** The promise of the Phase 1 plan: a GPU error is reproduced without a GPU by replacing the executor. */
	@Test
	void aSimulatedGpuErrorReachesThePerson() throws Exception {
		start("one", new StepExecutor() {
			@Override
			public StepKind kind() {
				return StepKind.PROCESS;
			}

			@Override
			public StepOutcome execute(StepWork work) throws IOException {
				Files.writeString(work.log(), "CUDA out of memory");
				return StepOutcome.failed("Not enough GPU memory");
			}

			@Override
			public void cancel() {
			}
		});

		String failed = await(approve(step("train", "")), "FAILED");
		assertThat(JsonPath.<String>read(failed, "$.steps[0].attempts[0].detail")).isEqualTo("Not enough GPU memory");
		assertThat(log(failed, 1)).isEqualTo("CUDA out of memory");
	}

	/** The worker was killed in the middle of a step and starts again. */
	@Test
	void anInterruptedStepIsReportedAndNotRepeated() throws Exception {
		start("one", new ProcessExecutor());
		String run = approve(step("echo x >> %s; sleep 60".formatted(temp.resolve("runs.txt")), ""));
		while (!Files.exists(temp.resolve("runs.txt"))) {
			Thread.sleep(50);
		}
		stopWorkers();
		assertThat(temp.resolve("one/claim.json")).exists();

		start("one", new ProcessExecutor());
		String failed = await(run, "FAILED");
		assertThat(JsonPath.<String>read(failed, "$.steps[0].attempts[0].detail")).contains("restarted");
		assertThat(temp.resolve("runs.txt")).hasContent("x\n");
	}

	private void start(String name, StepExecutor executor) throws Exception {
		WorkerConfig config = new WorkerConfig(URI.create("http://localhost:" + port), ws, name, "boyan", null, temp.resolve(name),
				List.of(), List.of(), List.of(), Duration.ofMillis(100), Duration.ofMillis(200));
		Worker worker = new Worker(config, List.of(executor));
		workers.add(worker);
		threads.add(Thread.ofPlatform().name("worker-" + name).start(worker));
		while (!get("/machines").contains("\"" + name + "\"")) {
			Thread.sleep(50);
		}
	}

	private static String step(String script, String outputs) {
		return """
				{"seq":1,"machine":"one","kind":"PROCESS","requires":[],"spec":{"profile":"test","command":["sh","-c","%s"],
				"timeoutSeconds":70,"inputs":[],"outputs":[%s]}}""".formatted(script, outputs);
	}

	private String approve(String steps) throws Exception {
		String run = JsonPath.read(post("/runs", """
				{"requestKey":"%s","projectId":"p","snapshotId":"S1","goal":"Test","resultMode":"ARTIFACTS","steps":[%s]}"""
				.formatted(UUID.randomUUID(), steps)), "$.id");
		post("/runs/" + run + "/approve", "");
		return run;
	}

	private String await(String run, String status) throws Exception {
		while (true) {
			String body = get("/runs/" + run);
			if (status.equals(JsonPath.read(body, "$.status"))) {
				return body;
			}
			Thread.sleep(50);
		}
	}

	private String log(String run, int seq) throws Exception {
		List<String> shas = JsonPath.read(run, "$.results[?(@.seq == %d && @.name == 'log.txt')].sha".formatted(seq));
		return get("/objects/" + shas.getFirst() + "/content");
	}

	private String get(String path) throws Exception {
		return call(HttpRequest.newBuilder(URI.create(base + path)).GET());
	}

	private String post(String path, String body) throws Exception {
		return call(HttpRequest.newBuilder(URI.create(base + path)).header("Content-Type", "application/json")
				.POST(BodyPublishers.ofString(body)));
	}

	private String call(HttpRequest.Builder request) throws Exception {
		var response = http.send(request.header("X-Actor", "boyan").build(), BodyHandlers.ofString());
		assertThat(response.statusCode()).as(response.body()).isBetween(200, 299);
		return response.body();
	}

}
