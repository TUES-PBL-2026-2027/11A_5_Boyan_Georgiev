package bg.tues.offload.workspace.web;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/** The workspace API end to end: HTTP → service → PostgreSQL (Testcontainers). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WorkspaceApiTests {

	@Autowired
	private MockMvc mvc;

	@Test
	void ownerCreatesWorkspaceAndManagesMembers() throws Exception {
		long ws = createWorkspace("boyan", "TUES team", "ENTERPRISE");

		addMember(ws, "boyan", "ivan", "ADMIN").andExpect(status().isCreated());
		addMember(ws, "ivan", "maria", "OPERATOR").andExpect(status().isCreated());

		mvc.perform(get("/api/workspaces/{ws}/members", ws).header("X-Actor", "maria"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].actor").value(contains("boyan", "ivan", "maria")))
				.andExpect(jsonPath("$[0].role").value("OWNER"));
	}

	@Test
	void rolesLimitWhoCanAddMembers() throws Exception {
		long ws = createWorkspace("owner1", "Team", "ENTERPRISE");
		addMember(ws, "owner1", "admin1", "ADMIN");
		addMember(ws, "owner1", "op1", "OPERATOR");

		addMember(ws, "admin1", "admin2", "ADMIN")
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.detail").value("Role ADMIN cannot add a member with role ADMIN"));
		addMember(ws, "op1", "op2", "OPERATOR").andExpect(status().isForbidden());
		addMember(ws, "owner1", "op1", "ADMIN").andExpect(status().isConflict());
	}

	@Test
	void personalWorkspaceKeepsItsSingleOwner() throws Exception {
		long ws = createWorkspace("solo", "Solo", "PERSONAL");

		addMember(ws, "solo", "friend", "OPERATOR")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value("A personal workspace has exactly one member"));
	}

	@Test
	void outsidersGetNotFound() throws Exception {
		long ws = createWorkspace("alice", "Alice", "PERSONAL");

		mvc.perform(get("/api/workspaces/{ws}", ws).header("X-Actor", "mallory"))
				.andExpect(status().isNotFound());
		mvc.perform(get("/api/workspaces/{ws}", 999_999).header("X-Actor", "alice"))
				.andExpect(status().isNotFound());
	}

	@Test
	void rejectsInvalidRequests() throws Exception {
		mvc.perform(post("/api/workspaces").contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"Team\",\"kind\":\"ENTERPRISE\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(post("/api/workspaces").header("X-Actor", "boyan").contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"  \",\"kind\":\"ENTERPRISE\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(post("/api/workspaces").header("X-Actor", "boyan").contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"Team\",\"kind\":\"GALAXY\"}"))
				.andExpect(status().isBadRequest());
	}

	private long createWorkspace(String actor, String name, String kind) throws Exception {
		String body = mvc.perform(post("/api/workspaces").header("X-Actor", actor)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"%s\",\"kind\":\"%s\"}".formatted(name, kind)))
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andExpect(jsonPath("$.kind").value(kind))
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.id")).longValue();
	}

	private ResultActions addMember(long ws, String actor, String newActor, String role) throws Exception {
		return mvc.perform(post("/api/workspaces/{ws}/members", ws).header("X-Actor", actor)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"actor\":\"%s\",\"role\":\"%s\"}".formatted(newActor, role)));
	}

}
