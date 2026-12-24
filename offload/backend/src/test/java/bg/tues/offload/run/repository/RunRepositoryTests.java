package bg.tues.offload.run.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import bg.tues.offload.TestcontainersConfiguration;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.MachineId;
import bg.tues.offload.machine.domain.MachineResources;
import bg.tues.offload.machine.domain.ResourceRequirements;
import bg.tues.offload.machine.repository.MachineRepository;
import bg.tues.offload.project.domain.ObjectRef;
import bg.tues.offload.project.domain.ObjectRefId;
import bg.tues.offload.project.domain.Project;
import bg.tues.offload.project.domain.ProjectId;
import bg.tues.offload.project.domain.Snapshot;
import bg.tues.offload.project.domain.SnapshotId;
import bg.tues.offload.project.repository.ObjectRefRepository;
import bg.tues.offload.project.repository.ProjectRepository;
import bg.tues.offload.project.repository.SnapshotRepository;
import bg.tues.offload.run.domain.ResultMode;
import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.RunId;
import bg.tues.offload.run.domain.Step;
import bg.tues.offload.run.domain.StepId;
import bg.tues.offload.run.domain.StepKind;
import bg.tues.offload.run.domain.StepSpec;
import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.domain.MemberId;
import bg.tues.offload.workspace.domain.Role;
import bg.tues.offload.workspace.domain.Workspace;
import bg.tues.offload.workspace.domain.WorkspaceKind;
import bg.tues.offload.workspace.repository.MemberRepository;
import bg.tues.offload.workspace.repository.WorkspaceRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** Runs, steps (spec as jsonb) and dependencies against the real schema. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class RunRepositoryTests {

	private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
	private static final StepSpec EVAL = new StepSpec("vision-eval-v1", List.of("python", "eval.py"),
			new ResourceRequirements(new BigDecimal("4"), 16_384, 12_288, List.of("cuda12")), 1800,
			List.of("snapshot:src"), List.of("metrics.json"));
	private static final StepSpec SUMMARY = new StepSpec("summarize-v1", List.of(), null, 120,
			List.of("result:1/metrics.json"), List.of("summary.json"));

	@Autowired
	private RunRepository runs;

	@Autowired
	private StepRepository steps;

	@Autowired
	private WorkspaceRepository workspaces;

	@Autowired
	private MemberRepository members;

	@Autowired
	private MachineRepository machines;

	@Autowired
	private ProjectRepository projects;

	@Autowired
	private ObjectRefRepository objects;

	@Autowired
	private SnapshotRepository snapshots;

	@Autowired
	private TestEntityManager entityManager;

	@Autowired
	private JdbcTemplate jdbc;

	private Long ws;

	private SnapshotId snapshot;

	@BeforeEach
	void setUp() {
		ws = workspaces.save(new Workspace("Team", WorkspaceKind.ENTERPRISE)).getId();
		members.save(new Member(new MemberId(ws, "maria"), Role.OPERATOR));
		MachineResources none = new MachineResources(BigDecimal.ZERO, 0, List.of(), List.of());
		machines.save(new Machine(new MachineId(ws, "GPU-02"), none, NOW));
		machines.save(new Machine(new MachineId(ws, "CPU-01"), none, NOW));
		ProjectId project = projects.save(new Project(new ProjectId(ws, "vision"), "Vision")).getId();
		String sha = "a".repeat(64);
		objects.save(new ObjectRef(new ObjectRefId(ws, sha), 1, "cache://a"));
		snapshot = snapshots.save(new Snapshot(new SnapshotId(project, "S17"), Map.of("eval.py", sha), NOW)).getId();
		entityManager.flush();
	}

	@Test
	void storesTheExamplePlanWithSpecAndDependencies() {
		RunId id = saveRun(UUID.randomUUID());
		steps.save(new Step(new StepId(id, 1), "GPU-02", StepKind.PROCESS, EVAL, Set.of()));
		steps.save(new Step(new StepId(id, 2), "CPU-01", StepKind.PROCESS, SUMMARY, Set.of(1)));
		steps.flush();
		entityManager.clear();

		List<Step> loaded = steps.findByIdWsAndIdRunIdOrderByIdSeqAsc(ws, id.getId());

		assertThat(loaded).extracting(Step::getMachine).containsExactly("GPU-02", "CPU-01");
		assertThat(loaded.get(0).getSpec()).isEqualTo(EVAL);
		assertThat(loaded.get(1).getRequires()).containsExactly(1);
		assertThat(runs.findById(id).orElseThrow().getSnapshot()).isEqualTo(snapshot);
		assertThat(jdbc.queryForObject("SELECT spec->'resources'->>'vramMib' FROM step WHERE seq = 1 AND run_id = ?",
				String.class, id.getId())).isEqualTo("12288");
		assertThat(jdbc.queryForObject("SELECT requires_seq FROM dependency WHERE run_id = ?", Integer.class, id.getId()))
				.isEqualTo(1);
	}

	@Test
	void findsTheRunOfARetriedRequestAndRejectsADuplicateKey() {
		UUID key = UUID.randomUUID();
		RunId id = saveRun(key);

		assertThat(runs.findByIdWsAndRequestedByAndRequestKey(ws, "maria", key)).get()
				.extracting(Run::getId).isEqualTo(id);

		runs.save(new Run(new RunId(ws, UUID.randomUUID()), snapshot, "maria", key, "Again", ResultMode.ARTIFACTS, NOW));
		assertThatThrownBy(() -> runs.flush()).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void approvalIsPersisted() {
		RunId id = saveRun(UUID.randomUUID());
		runs.findById(id).orElseThrow().approve("maria", NOW.plusSeconds(5));
		runs.flush();
		entityManager.clear();

		Run loaded = runs.findById(id).orElseThrow();
		assertThat(loaded.isApproved()).isTrue();
		assertThat(loaded.getApprovedAt()).isEqualTo(NOW.plusSeconds(5));
	}

	private RunId saveRun(UUID requestKey) {
		Run run = new Run(new RunId(ws, UUID.randomUUID()), snapshot, "maria", requestKey, "Evaluate D4",
				ResultMode.ARTIFACTS, NOW);
		return runs.saveAndFlush(run).getId();
	}

}
