package bg.tues.offload.machine.web;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bg.tues.offload.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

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
