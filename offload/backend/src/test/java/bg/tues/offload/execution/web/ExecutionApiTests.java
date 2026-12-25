package bg.tues.offload.execution.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import bg.tues.offload.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** The life of attempts through the real API and database; the test plays the role of the machines. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ExecutionApiTests {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	private long ws;

	@BeforeEach
	void setUp() throws Exception {
		String body = mvc.perform(post("/api/workspaces").header("X-Actor", "boyan").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Team\",\"kind\":\"ENTERPRISE\"}")).andReturn().getResponse().getContentAsString();
		ws = ((Number) JsonPath.read(body, "$.id")).longValue();
		for (String machine : List.of("gpu", "cpu")) {
			send("/machines", "{\"name\":\"%s\",\"resources\":{\"cpuFree\":4,\"ramFreeMib\":4096}}".formatted(machine));
		}
		send("/projects", "{\"id\":\"vision\",\"name\":\"Vision\"}");
		send("/projects/vision/snapshots", "{\"id\":\"S1\",\"files\":[{\"path\":\"eval.py\",\"sha\":\"%s\"}]}"
				.formatted(upload("print(1)"))).andExpect(status().isCreated());
	}

	@Test
	void twoDependentStepsRunInOrderAndPassTheResultOn() throws Exception {
		String run = approvedRun();
		claim("cpu").andExpect(status().isNoContent()); // step 2 waits for step 1

		UUID key = UUID.randomUUID();
		claim("gpu", key).andExpect(status().isOk()).andExpect(jsonPath("$.seq").value(1))
				.andExpect(jsonPath("$.files['eval.py']").exists());
		claim("gpu", key).andExpect(status().isOk()).andExpect(jsonPath("$.attempt").value(1)); // lost answer, same attempt
		claim("gpu").andExpect(status().isConflict());
		status(run).andExpect(jsonPath("$.status").value("RUNNING"))
				.andExpect(jsonPath("$.steps[*].status").value(contains("RUNNING", "WAITING")))
				.andExpect(jsonPath("$.safeToDisconnect").value(true));

		String sha = upload("{\"loss\":0.1}");
		complete(run, 1, 1, key, "SUCCEEDED", "").andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.detail").value(containsString("metrics.json")));
		complete(run, 1, 1, key, "SUCCEEDED", output("metrics.json", sha)).andExpect(status().isNoContent());
		complete(run, 1, 1, key, "SUCCEEDED", output("metrics.json", sha)).andExpect(status().isNoContent());
		complete(run, 1, 1, key, "FAILED", "").andExpect(status().isConflict());
		complete(run, 1, 1, UUID.randomUUID(), "SUCCEEDED", "").andExpect(status().isNotFound());

		UUID second = UUID.randomUUID();
		claim("cpu", second).andExpect(status().isOk()).andExpect(jsonPath("$.inputs[0].name").value("metrics.json"))
				.andExpect(jsonPath("$.inputs[0].sha").value(sha));
		complete(run, 2, 1, second, "SUCCEEDED", "").andExpect(status().isNoContent());
		status(run).andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.results[0].name").value("metrics.json"));
		send("/runs/" + run + "/cancel", "").andExpect(status().isConflict());
	}

	@Test
	void failedStepBlocksTheRestUntilAPersonRetries() throws Exception {
		String run = approvedRun();
		UUID key = UUID.randomUUID();
		claim("gpu", key);
		complete(run, 1, 1, key, "FAILED", "");
		status(run).andExpect(jsonPath("$.status").value("FAILED"))
				.andExpect(jsonPath("$.steps[*].status").value(contains("FAILED", "BLOCKED")));
		claim("gpu").andExpect(status().isNoContent()); // nothing repeats by itself

		send("/runs/" + run + "/retry", "").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("QUEUED"));
		claim("gpu").andExpect(jsonPath("$.attempt").value(2));
	}

	@Test
	void runningStepIsCancelledOnlyWhenTheMachineConfirms() throws Exception {
		String run = approvedRun();
		UUID key = UUID.randomUUID();
		claim("gpu", key);
		complete(run, 1, 1, key, "CANCELLED", "").andExpect(status().isConflict()); // nobody asked
		send("/runs/" + run + "/cancel", "").andExpect(jsonPath("$.status").value("CANCELLING"));

		send(attempt(run, 1, 1) + "/renew", "{\"claimKey\":\"%s\"}".formatted(key))
				.andExpect(jsonPath("$.cancelRequested").value(true));
		complete(run, 1, 1, key, "CANCELLED", "").andExpect(status().isNoContent());
		status(run).andExpect(jsonPath("$.status").value("CANCELLED"));
		claim("gpu").andExpect(status().isNoContent());
	}

	@Test
	void silentMachineKeepsItsStepUntilItReturnsOrAPersonConfirms() throws Exception {
		String run = approvedRun();
		UUID key = UUID.randomUUID();
		claim("gpu", key);
		send("/runs/" + run + "/steps/1/confirm-stopped", "").andExpect(status().isConflict()); // still reporting

		loseConnection(run);
		status(run).andExpect(jsonPath("$.steps[0].status").value("CONNECTION_LOST"));
		send("/runs/" + run + "/retry", "").andExpect(status().isConflict());
		send(attempt(run, 1, 1) + "/renew", "{\"claimKey\":\"%s\"}".formatted(key)).andExpect(status().isOk());
		status(run).andExpect(jsonPath("$.steps[0].status").value("RUNNING")); // it came back

		loseConnection(run);
		send("/runs/" + run + "/steps/1/confirm-stopped", "").andExpect(status().isNoContent());
		send("/runs/" + run + "/retry", "").andExpect(status().isOk());
		claim("gpu").andExpect(jsonPath("$.attempt").value(2));
		complete(run, 1, 1, key, "SUCCEEDED", output("metrics.json", upload("late"))).andExpect(status().isConflict());
	}

	@Test
	void disabledMachineOrOneWithoutResourcesGetsNoWork() throws Exception {
		approvedRun();
		send("/machines/gpu/disable", "");
		claim("gpu").andExpect(status().isNoContent());
		send("/machines/gpu/enable", "");
		mvc.perform(put("/api/workspaces/{ws}/machines/gpu/resources", ws).header("X-Actor", "boyan")
				.contentType(MediaType.APPLICATION_JSON).content("{\"cpuFree\":0,\"ramFreeMib\":0}"));
		claim("gpu").andExpect(status().isNoContent());
	}

	@Test
	void simultaneousClaimsFillTheSlotOnce() throws Exception {
		approvedRun();
		approvedRun();
		try (var pool = Executors.newFixedThreadPool(6)) {
			List<Future<Integer>> answers = new ArrayList<>();
			for (int i = 0; i < 6; i++) {
				answers.add(pool.submit(() -> claim("gpu").andReturn().getResponse().getStatus()));
			}
			List<Integer> codes = new ArrayList<>();
			for (Future<Integer> answer : answers) {
				codes.add(answer.get());
			}
			assertThat(codes).containsOnlyOnce(200).contains(409);
		}
	}

	@Test
	void waitingRunSeesItsPlaceInTheQueue() throws Exception {
		approvedRun();
		String second = approvedRun();
		status(second).andExpect(jsonPath("$.steps[0].stepsAhead").value(1));
		claim("gpu");
		status(second).andExpect(jsonPath("$.steps[0].stepsAhead").value(1));
	}

	private void loseConnection(String run) {
		jdbc.update("""
				UPDATE attempt SET started_at = now() - interval '10 minutes', lease_until = now() - interval '5 minutes'
				WHERE run_id = ?::uuid AND state = 'active'""", run);
	}

	private String approvedRun() throws Exception {
		String body = send("/runs", """
				{"projectId":"vision","snapshotId":"S1","requestKey":"%s","goal":"Evaluate","resultMode":"ARTIFACTS","steps":[
				 {"seq":1,"kind":"PROCESS","machine":"gpu","spec":{"profile":"eval","resources":{"cpu":1},"outputs":["metrics.json"]}},
				 {"seq":2,"kind":"PROCESS","machine":"cpu","requires":[1],"spec":{"profile":"summary"}}]}"""
				.formatted(UUID.randomUUID())).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(body, "$.id");
		send("/runs/" + id + "/approve", "").andExpect(status().isOk());
		return id;
	}

	private ResultActions claim(String machine) throws Exception {
		return claim(machine, UUID.randomUUID());
	}

	private ResultActions claim(String machine, UUID key) throws Exception {
		return send("/machines/" + machine + "/claim", "{\"claimKey\":\"%s\"}".formatted(key));
	}

	private ResultActions complete(String run, int seq, int no, UUID key, String state, String outputs) throws Exception {
		return send(attempt(run, seq, no) + "/complete",
				"{\"claimKey\":\"%s\",\"state\":\"%s\",\"exitCode\":0,\"outputs\":[%s]}".formatted(key, state, outputs));
	}

	private static String attempt(String run, int seq, int no) {
		return "/runs/%s/steps/%d/attempts/%d".formatted(run, seq, no);
	}

	private static String output(String name, String sha) {
		return "{\"name\":\"%s\",\"kind\":\"METRICS\",\"sha\":\"%s\"}".formatted(name, sha);
	}

	private String upload(String text) throws Exception {
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		mvc.perform(put("/api/workspaces/{ws}/objects/{sha}/content", ws, sha).header("X-Actor", "boyan").content(bytes))
				.andExpect(status().isOk());
		return sha;
	}

	private ResultActions status(String run) throws Exception {
		return mvc.perform(get("/api/workspaces/{ws}/runs/{run}", ws, run).header("X-Actor", "boyan"));
	}

	private static org.springframework.test.web.servlet.result.StatusResultMatchers status() {
		return org.springframework.test.web.servlet.result.MockMvcResultMatchers.status();
	}

	private ResultActions send(String path, String json) throws Exception {
		return mvc.perform(post("/api/workspaces/" + ws + path).header("X-Actor", "boyan")
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

}
