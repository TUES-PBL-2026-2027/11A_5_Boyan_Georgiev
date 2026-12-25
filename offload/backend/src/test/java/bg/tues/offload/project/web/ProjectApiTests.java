package bg.tues.offload.project.web;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bg.tues.offload.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Projects → objects → snapshots end to end against PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProjectApiTests {

	private static final String SHA_A = "a".repeat(64);
	private static final String SHA_B = "b".repeat(64);

	@Autowired
	private MockMvc mvc;

	@Test
	void createProjectRegisterObjectsAndTakeASnapshot() throws Exception {
		long ws = createTeam("owner-p");
		send(ws, "owner-p", "/projects", "{\"id\":\"vision\",\"name\":\"Vision model\"}")
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/workspaces/%d/projects/vision".formatted(ws)));

		registerObject(ws, "owner-p", SHA_A, 120).andExpect(status().isCreated());
		registerObject(ws, "owner-p", SHA_A, 120).andExpect(status().isOk());
		registerObject(ws, "owner-p", SHA_A, 999).andExpect(status().isConflict());
		registerObject(ws, "owner-p", SHA_B, 4096).andExpect(status().isCreated());

		send(ws, "owner-p", "/projects/vision/snapshots", """
				{"id":"S17","files":[{"path":"src/train.py","sha":"%s"},{"path":"data/d4.csv","sha":"%s"}]}"""
				.formatted(SHA_A, SHA_B))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.files[*].path").value(contains("data/d4.csv", "src/train.py")));

		mvc.perform(get("/api/workspaces/{ws}/projects/vision/snapshots", ws).header("X-Actor", "owner-p"))
				.andExpect(jsonPath("$[0].id").value("S17"))
				.andExpect(jsonPath("$[0].fileCount").value(2));
		mvc.perform(get("/api/workspaces/{ws}/projects/vision/snapshots/S17", ws).header("X-Actor", "owner-p"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.files[1].sha").value(SHA_A));
	}

	@Test
	void contentIsUploadedOnceVerifiedAndDownloaded() throws Exception {
		long ws = createTeam("owner-u");
		byte[] bytes = "print('hello')".getBytes(StandardCharsets.UTF_8);
		String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		String content = "/api/workspaces/{ws}/objects/{sha}/content";

		send(ws, "owner-u", "/objects/missing", "[\"%s\"]".formatted(sha)).andExpect(jsonPath("$[0]").value(sha));
		mvc.perform(put(content, ws, SHA_A).header("X-Actor", "owner-u").content(bytes)).andExpect(status().isBadRequest());
		mvc.perform(put(content, ws, sha).header("X-Actor", "stranger").content(bytes)).andExpect(status().isNotFound());
		mvc.perform(put(content, ws, sha).header("X-Actor", "owner-u").content(bytes)).andExpect(status().isOk())
				.andExpect(jsonPath("$.byteCount").value(bytes.length));
		send(ws, "owner-u", "/objects/missing", "[\"%s\"]".formatted(sha)).andExpect(jsonPath("$").isEmpty());

		mvc.perform(get(content, ws, sha).header("X-Actor", "owner-u")).andExpect(content().bytes(bytes));
		mvc.perform(get(content, ws, SHA_A).header("X-Actor", "owner-u")).andExpect(status().isNotFound());
		long other = createTeam("owner-v");
		mvc.perform(get(content, other, sha).header("X-Actor", "owner-v")).andExpect(status().isNotFound());
	}

	@Test
	void invalidSnapshotsAreRejected() throws Exception {
		long ws = createTeam("owner-q");
		send(ws, "owner-q", "/projects", "{\"id\":\"vision\",\"name\":\"Vision\"}").andExpect(status().isCreated());
		registerObject(ws, "owner-q", SHA_A, 1).andExpect(status().isCreated());
		String snapshots = "/projects/vision/snapshots";

		send(ws, "owner-q", snapshots, snapshot("S1", "../../etc/passwd", SHA_A)).andExpect(status().isBadRequest());
		send(ws, "owner-q", snapshots, snapshot("S1", "a.py", SHA_B))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.detail").value("Unknown objects, register them first: [%s]".formatted(SHA_B)));
		send(ws, "owner-q", snapshots, """
				{"id":"S1","files":[{"path":"a.py","sha":"%1$s"},{"path":"a.py","sha":"%1$s"}]}""".formatted(SHA_A))
				.andExpect(status().isBadRequest());
		send(ws, "owner-q", snapshots, snapshot("S1", "a.py", SHA_A)).andExpect(status().isCreated());
		send(ws, "owner-q", snapshots, snapshot("S1", "a.py", SHA_A)).andExpect(status().isConflict());
		send(ws, "owner-q", "/projects/ghost/snapshots", snapshot("S1", "a.py", SHA_A)).andExpect(status().isNotFound());
	}

	@Test
	void strangersSeeNothingAndOperatorsCannotCreateProjects() throws Exception {
		long ws = createTeam("owner-r");
		send(ws, "owner-r", "/members", "{\"actor\":\"op-r\",\"role\":\"OPERATOR\"}").andExpect(status().isCreated());

		send(ws, "op-r", "/projects", "{\"id\":\"vision\",\"name\":\"Vision\"}").andExpect(status().isForbidden());
		mvc.perform(get("/api/workspaces/{ws}/projects", ws).header("X-Actor", "stranger"))
				.andExpect(status().isNotFound());
		registerObject(ws, "stranger", SHA_A, 1).andExpect(status().isNotFound());
	}

	private static String snapshot(String id, String path, String sha) {
		return "{\"id\":\"%s\",\"files\":[{\"path\":\"%s\",\"sha\":\"%s\"}]}".formatted(id, path, sha);
	}

	private ResultActions registerObject(long ws, String actor, String sha, long bytes) throws Exception {
		return send(ws, actor, "/objects",
				"{\"sha\":\"%s\",\"byteCount\":%d,\"locator\":\"cache://%s/%d\"}".formatted(sha, bytes, sha, bytes));
	}

	private ResultActions send(long ws, String actor, String path, String json) throws Exception {
		return mvc.perform(post("/api/workspaces/{ws}" + path, ws).header("X-Actor", actor)
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private long createTeam(String owner) throws Exception {
		String body = mvc.perform(post("/api/workspaces").header("X-Actor", owner)
						.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Team\",\"kind\":\"ENTERPRISE\"}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.id")).longValue();
	}

}
