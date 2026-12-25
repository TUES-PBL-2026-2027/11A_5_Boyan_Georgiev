package bg.tues.offload.machine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bg.tues.offload.TestcontainersConfiguration;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.MachineResources;
import bg.tues.offload.machine.service.MachineService;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The machine API end to end: HTTP → service → PostgreSQL (Testcontainers). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MachineApiTests {

	private static final String DESKTOP = """
			{"name":"desktop","resources":{"cpuFree":8,"ramFreeMib":16384,
			 "gpus":[{"model":"RTX 3060","vramFreeMib":12288}],"environments":["java21","cuda12"]}}""";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private MachineService service;

	@Autowired
	private PlatformTransactionManager transactions;

	@Test
	void registerHeartbeatAndList() throws Exception {
		long ws = createTeam("owner-a");

		mvc.perform(post("/api/workspaces/{ws}/machines", ws).header("X-Actor", "owner-a")
						.contentType(MediaType.APPLICATION_JSON).content(DESKTOP))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/workspaces/%d/machines/desktop".formatted(ws)))
				.andExpect(jsonPath("$.enabled").value(true))
				.andExpect(jsonPath("$.gpus[0].vramFreeMib").value(12288));

		mvc.perform(put("/api/workspaces/{ws}/machines/desktop/resources", ws).header("X-Actor", "owner-a")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"cpuFree\":1.5,\"ramFreeMib\":2048,\"environments\":[\"java21\"]}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cpuFree").value(1.5))
				.andExpect(jsonPath("$.gpus").isEmpty());

		mvc.perform(get("/api/workspaces/{ws}/machines", ws).header("X-Actor", "owner-a"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].name").value(contains("desktop")));
	}

	@Test
	void disabledMachineIsNotAvailableUntilEnabledAgain() throws Exception {
		long ws = createTeam("owner-b");
		register(ws, "owner-b").andExpect(status().isCreated());
		String availability = "/api/workspaces/{ws}/machines/desktop/availability";

		mvc.perform(get(availability, ws).header("X-Actor", "owner-b")
						.param("cpu", "2").param("ramMib", "4096").param("vramMib", "8192").param("env", "java21"))
				.andExpect(jsonPath("$.available").value(true));

		mvc.perform(post("/api/workspaces/{ws}/machines/desktop/disable", ws).header("X-Actor", "owner-b"))
				.andExpect(jsonPath("$.enabled").value(false));
		mvc.perform(get(availability, ws).header("X-Actor", "owner-b").param("env", "python3"))
				.andExpect(jsonPath("$.available").value(false))
				.andExpect(jsonPath("$.reasons").value(contains("machine is disabled", "missing environments: python3")));

		mvc.perform(post("/api/workspaces/{ws}/machines/desktop/enable", ws).header("X-Actor", "owner-b"))
				.andExpect(jsonPath("$.enabled").value(true));
		mvc.perform(get(availability, ws).header("X-Actor", "owner-b"))
				.andExpect(jsonPath("$.available").value(true));
	}

	@Test
	void rolesAndValidation() throws Exception {
		long ws = createTeam("owner-c");
		mvc.perform(post("/api/workspaces/{ws}/members", ws).header("X-Actor", "owner-c")
				.contentType(MediaType.APPLICATION_JSON).content("{\"actor\":\"op-c\",\"role\":\"OPERATOR\"}"));

		register(ws, "op-c").andExpect(status().isForbidden());
		register(ws, "stranger").andExpect(status().isNotFound());
		register(ws, "owner-c").andExpect(status().isCreated());
		register(ws, "owner-c").andExpect(status().isConflict());

		mvc.perform(post("/api/workspaces/{ws}/machines", ws).header("X-Actor", "owner-c")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"bad name/x\",\"resources\":{\"cpuFree\":1,\"ramFreeMib\":1}}"))
				.andExpect(status().isBadRequest());
		mvc.perform(put("/api/workspaces/{ws}/machines/desktop/resources", ws).header("X-Actor", "owner-c")
						.contentType(MediaType.APPLICATION_JSON).content("{\"cpuFree\":-1,\"ramFreeMib\":1}"))
				.andExpect(status().isBadRequest());
		mvc.perform(get("/api/workspaces/{ws}/machines/ghost", ws).header("X-Actor", "op-c"))
				.andExpect(status().isNotFound());
	}

	@Test
	void aKeyIsForManagersAndIsShownOnce() throws Exception {
		long ws = createTeam("owner-d");
		mvc.perform(post("/api/workspaces/{ws}/members", ws).header("X-Actor", "owner-d")
				.contentType(MediaType.APPLICATION_JSON).content("{\"actor\":\"op-d\",\"role\":\"OPERATOR\"}"));
		String key = "/api/workspaces/{ws}/machines/gpu/key";

		mvc.perform(post(key, ws).header("X-Actor", "op-d")).andExpect(status().isForbidden());
		mvc.perform(post("/api/workspaces/{ws}/machines/{name}/key", ws, "bad name").header("X-Actor", "owner-d"))
				.andExpect(status().isBadRequest());
		mvc.perform(post(key, ws).header("X-Actor", "owner-d")).andExpect(status().isCreated())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.key").value(startsWith(ws + ".gpu.")));
		mvc.perform(get("/api/workspaces/{ws}/machines/gpu", ws).header("X-Actor", "op-d"))
				.andExpect(jsonPath("$.hasKey").value(true)).andExpect(jsonPath("$.lastSeen").value(nullValue()))
				.andExpect(jsonPath("$.key").doesNotExist());

		mvc.perform(delete(key, ws).header("X-Actor", "op-d")).andExpect(status().isForbidden());
		mvc.perform(delete(key, ws).header("X-Actor", "owner-d")).andExpect(status().isNoContent());
		mvc.perform(get("/api/workspaces/{ws}/machines/gpu", ws).header("X-Actor", "owner-d"))
				.andExpect(jsonPath("$.hasKey").value(false));
	}

	/** The heartbeat read the machine before the pause and is saved after it. */
	@Test
	void aHeartbeatAtTheSameMomentDoesNotUndoAPauseOrARemovedKey() throws Exception {
		long ws = createTeam("owner-e");
		register(ws, "owner-e");
		service.issueKey(ws, "owner-e", "desktop");
		MachineResources busy = new MachineResources(BigDecimal.ONE, 1, List.of(), List.of());

		new TransactionTemplate(transactions).executeWithoutResult(heartbeat -> {
			service.reportResources(ws, "owner-e", "desktop", busy);
			CompletableFuture.runAsync(() -> {
				service.disable(ws, "owner-e", "desktop");
				service.removeKey(ws, "owner-e", "desktop");
			}).join();
		});

		Machine machine = service.get(ws, "owner-e", "desktop");
		assertThat(machine.getResources().ramFreeMib()).isEqualTo(1);
		assertThat(machine.isEnabled()).isFalse();
		assertThat(machine.hasKey()).isFalse();
	}

	private ResultActions register(long ws, String actor) throws Exception {
		return mvc.perform(post("/api/workspaces/{ws}/machines", ws).header("X-Actor", actor)
				.contentType(MediaType.APPLICATION_JSON).content(DESKTOP));
	}

	private long createTeam(String owner) throws Exception {
		String body = mvc.perform(post("/api/workspaces").header("X-Actor", owner)
						.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Team\",\"kind\":\"ENTERPRISE\"}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.id")).longValue();
	}

}
