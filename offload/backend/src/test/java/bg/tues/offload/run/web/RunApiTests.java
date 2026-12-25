package bg.tues.offload.run.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bg.tues.offload.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Propose → retry → approve, using the two-step plan from docs/example-plan.json. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RunApiTests {

	private static final String SHA = "a".repeat(64);
	private static final String MACHINE = """
			{"name":"%s","resources":{"cpuFree":8,"ramFreeMib":32768,
			 "gpus":[{"model":"RTX 4090","vramFreeMib":24576}],"environments":["python3","cuda12"]}}""";

	@Autowired
	private MockMvc mvc;

	private long ws;

	@BeforeEach
	void setUpWorkspace() throws Exception {
		String body = mvc.perform(post("/api/workspaces").header("X-Actor", "boyan")
						.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Team\",\"kind\":\"ENTERPRISE\"}"))
				.andReturn().getResponse().getContentAsString();
		ws = ((Number) JsonPath.read(body, "$.id")).longValue();
		send("boyan", "/members", "{\"actor\":\"maria\",\"role\":\"OPERATOR\"}").andExpect(status().isCreated());
		send("boyan", "/members", "{\"actor\":\"ivan\",\"role\":\"OPERATOR\"}").andExpect(status().isCreated());
		send("boyan", "/machines", MACHINE.formatted("GPU-02")).andExpect(status().isCreated());
		send("boyan", "/machines", MACHINE.formatted("CPU-01")).andExpect(status().isCreated());
		send("boyan", "/projects", "{\"id\":\"vision\",\"name\":\"Vision\"}").andExpect(status().isCreated());
		send("maria", "/objects", "{\"sha\":\"%s\",\"byteCount\":10,\"locator\":\"cache://a\"}".formatted(SHA))
				.andExpect(status().isCreated());
		send("maria", "/projects/vision/snapshots", "{\"id\":\"S17\",\"files\":[{\"path\":\"eval.py\",\"sha\":\"%s\"}]}"
				.formatted(SHA)).andExpect(status().isCreated());
	}

	@Test
	void proposeRetryAndApproveTheExamplePlan() throws Exception {
		String key = UUID.randomUUID().toString();
		String created = send("maria", "/runs", plan(key, "CPU-01")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PROPOSED"))
				.andExpect(jsonPath("$.steps[*].machine").value(contains("GPU-02", "CPU-01")))
				.andExpect(jsonPath("$.steps[1].requires").value(contains(1)))
				.andExpect(jsonPath("$.steps[0].spec.resources.vramMib").value(12288))
				.andExpect(jsonPath("$.steps[1].spec.timeoutSeconds").value(120))
				.andReturn().getResponse().getContentAsString();
		String runId = JsonPath.read(created, "$.id");

		send("maria", "/runs", plan(key, "CPU-01")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(runId));
		send("maria", "/runs", plan(key, "GPU-02")).andExpect(status().isConflict());

		send("ivan", "/runs/" + runId + "/approve", "").andExpect(status().isNotFound());
		send("maria", "/runs/" + runId + "/approve", "").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("QUEUED"))
				.andExpect(jsonPath("$.approvedBy").value("maria"));
		send("boyan", "/runs/" + runId + "/approve", "").andExpect(status().isConflict());

		mvc.perform(get("/api/workspaces/{ws}/runs", ws).header("X-Actor", "boyan"))
				.andExpect(jsonPath("$[0].id").value(runId));
		mvc.perform(get("/api/workspaces/{ws}/runs", ws).header("X-Actor", "ivan"))
				.andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void identicalRequestsAtTheSameMomentCreateOneRun() throws Exception {
		String plan = plan(UUID.randomUUID().toString(), "CPU-01");
		try (var pool = Executors.newFixedThreadPool(6)) {
			List<Future<String>> answers = new ArrayList<>();
			for (int i = 0; i < 6; i++) {
				answers.add(pool.submit(() -> send("maria", "/runs", plan).andExpect(status().is2xxSuccessful())
						.andReturn().getResponse().getContentAsString()));
			}
			Set<String> ids = new HashSet<>();
			for (Future<String> answer : answers) {
				ids.add(JsonPath.read(answer.get(), "$.id"));
			}
			assertThat(ids).hasSize(1);
		}
	}

	@Test
	void invalidPlansAreRejectedBeforeAnythingIsStored() throws Exception {
		String cyclic = plan(UUID.randomUUID().toString(), "CPU-01").replace("\"requires\":[]", "\"requires\":[2]");
		send("maria", "/runs", cyclic).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.detail").value(containsString("step 1 requires step 2")));

		send("maria", "/runs", plan(UUID.randomUUID().toString(), "laptop"))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.detail").value(containsString("machine 'laptop' is not registered")));

		send("maria", "/runs", plan(UUID.randomUUID().toString(), "CPU-01").replace("S17", "S99"))
				.andExpect(status().isNotFound());
		send("maria", "/runs", "{\"projectId\":\"vision\",\"snapshotId\":\"S17\",\"goal\":\"x\",\"resultMode\":\"PATCH\",\"steps\":[]}")
				.andExpect(status().isBadRequest());

		mvc.perform(get("/api/workspaces/{ws}/runs", ws).header("X-Actor", "maria")).andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void offloadChoosesMachinesAndExplainsWhy() throws Exception {
		send("boyan", "/machines/GPU-02/disable", "").andExpect(status().isOk());
		String automatic = """
				{"projectId":"vision","snapshotId":"S17","requestKey":"%s","goal":"Run tests","resultMode":"PATCH",
				 "policy":"RESOURCE_BASED",
				 "steps":[{"seq":1,"kind":"PROCESS","spec":{"profile":"pytest-v1","resources":{"cpu":2,"ramMib":2048}}}]}"""
				.formatted(UUID.randomUUID());

		send("maria", "/runs", automatic).andExpect(status().isCreated())
				.andExpect(jsonPath("$.steps[0].machine").value("CPU-01"))
				.andExpect(jsonPath("$.placements[0].policy").value("RESOURCE_BASED"))
				.andExpect(jsonPath("$.placements[0].reason").value(containsString("most free resources")));

		String tooBig = automatic.replace("\"ramMib\":2048", "\"ramMib\":999999")
				.replaceFirst("[0-9a-f-]{36}", UUID.randomUUID().toString());
		send("maria", "/runs", tooBig).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.detail").value(containsString("GPU-02: machine is disabled")))
				.andExpect(jsonPath("$.detail").value(containsString("CPU-01: needs 999999 MiB free RAM")));
	}

	private static String plan(String requestKey, String secondMachine) {
		return """
				{"projectId":"vision","snapshotId":"S17","requestKey":"%s","goal":"Evaluate D4","resultMode":"ARTIFACTS",
				 "steps":[
				  {"seq":1,"kind":"PROCESS","machine":"GPU-02","requires":[],
				   "spec":{"profile":"vision-eval-v1","command":["python","eval.py"],"timeoutSeconds":1800,
				           "resources":{"cpu":4,"ramMib":16384,"vramMib":12288,"environments":["cuda12"]},
				           "inputs":["snapshot:src"],"outputs":["metrics.json"]}},
				  {"seq":2,"kind":"PROCESS","machine":"%s","requires":[1],
				   "spec":{"profile":"summarize-v1","timeoutSeconds":120,
				           "resources":{"cpu":2,"ramMib":4096},
				           "inputs":["result:1/metrics.json"],"outputs":["summary.json"]}}]}"""
				.formatted(requestKey, secondMachine);
	}

	private ResultActions send(String actor, String path, String json) throws Exception {
		return mvc.perform(post("/api/workspaces/{ws}" + path, ws).header("X-Actor", actor)
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

}
