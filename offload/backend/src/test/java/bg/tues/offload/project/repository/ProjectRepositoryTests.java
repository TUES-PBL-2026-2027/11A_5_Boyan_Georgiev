package bg.tues.offload.project.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import bg.tues.offload.TestcontainersConfiguration;
import bg.tues.offload.project.domain.ObjectRef;
import bg.tues.offload.project.domain.ObjectRefId;
import bg.tues.offload.project.domain.Project;
import bg.tues.offload.project.domain.ProjectId;
import bg.tues.offload.project.domain.Snapshot;
import bg.tues.offload.project.domain.SnapshotId;
import bg.tues.offload.workspace.domain.Workspace;
import bg.tues.offload.workspace.domain.WorkspaceKind;
import bg.tues.offload.workspace.repository.WorkspaceRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

/** Projects, objects and snapshots with their file lists against the real schema. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class ProjectRepositoryTests {

	private static final String SHA_A = "a".repeat(64);
	private static final String SHA_B = "b".repeat(64);
	private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");

	@Autowired
	private WorkspaceRepository workspaces;

	@Autowired
	private ProjectRepository projects;

	@Autowired
	private ObjectRefRepository objects;

	@Autowired
	private SnapshotRepository snapshots;

	@Autowired
	private TestEntityManager entityManager;

	private Long ws;

	private ProjectId vision;

	@BeforeEach
	void setUp() {
		ws = workspaces.save(new Workspace("Team", WorkspaceKind.ENTERPRISE)).getId();
		vision = projects.save(new Project(new ProjectId(ws, "vision"), "Vision model")).getId();
		objects.save(new ObjectRef(new ObjectRefId(ws, SHA_A), 120, "cache://a"));
		objects.save(new ObjectRef(new ObjectRefId(ws, SHA_B), 4096, "cache://b"));
	}

	@Test
	void snapshotFilesAreStoredInSnapshotFileTable() {
		SnapshotId id = new SnapshotId(vision, "S17");
		snapshots.saveAndFlush(new Snapshot(id, Map.of("src/train.py", SHA_A, "data/d4.csv", SHA_B), NOW));
		entityManager.clear();

		Snapshot loaded = snapshots.findById(id).orElseThrow();

		assertThat(loaded.getCreatedAt()).isEqualTo(NOW);
		assertThat(loaded.getFiles()).containsExactly(Map.entry("data/d4.csv", SHA_B), Map.entry("src/train.py", SHA_A));
	}

	@Test
	void fileWithUnregisteredObjectIsRejectedByTheDatabase() {
		String unknown = "c".repeat(64);
		snapshots.save(new Snapshot(new SnapshotId(vision, "S1"), Map.of("x.py", unknown), NOW));

		assertThatThrownBy(() -> snapshots.flush()).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void findsOnlyRegisteredHashesOfTheSameWorkspace() {
		Long other = workspaces.save(new Workspace("Other", WorkspaceKind.ENTERPRISE)).getId();
		String otherSha = "d".repeat(64);
		objects.saveAndFlush(new ObjectRef(new ObjectRefId(other, otherSha), 1, "cache://d"));

		assertThat(objects.findExistingShas(ws, List.of(SHA_A, otherSha, "e".repeat(64)))).containsExactly(SHA_A);
	}

	@Test
	void listsProjectsAndSnapshotsNewestFirst() {
		projects.save(new Project(new ProjectId(ws, "api"), "API"));
		snapshots.save(new Snapshot(new SnapshotId(vision, "S1"), Map.of("a.py", SHA_A), NOW));
		snapshots.save(new Snapshot(new SnapshotId(vision, "S2"), Map.of("a.py", SHA_B), NOW.plusSeconds(60)));
		snapshots.flush();

		assertThat(projects.findByIdWsOrderByIdIdAsc(ws)).extracting(Project::getProjectId).containsExactly("api", "vision");
		assertThat(snapshots.findByIdWsAndIdProjectIdOrderByCreatedAtDesc(ws, "vision"))
				.extracting(snapshot -> snapshot.getId().getId()).containsExactly("S2", "S1");
	}

}
