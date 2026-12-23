package bg.tues.offload.machine.repository;

import static org.assertj.core.api.Assertions.assertThat;

import bg.tues.offload.TestcontainersConfiguration;
import bg.tues.offload.machine.domain.GpuInfo;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.MachineId;
import bg.tues.offload.machine.domain.MachineResources;
import bg.tues.offload.workspace.domain.Workspace;
import bg.tues.offload.workspace.domain.WorkspaceKind;
import bg.tues.offload.workspace.repository.WorkspaceRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** Maps Machine, including the jsonb GPU list and the text[] environments, against PostgreSQL. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MachineRepositoryTests {

	private static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");

	@Autowired
	private MachineRepository machines;

	@Autowired
	private WorkspaceRepository workspaces;

	@Autowired
	private TestEntityManager entityManager;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void storesGpusAsJsonAndEnvironmentsAsTextArray() {
		Long ws = workspaces.save(new Workspace("Team", WorkspaceKind.ENTERPRISE)).getId();
		MachineResources resources = new MachineResources(new BigDecimal("5.5"), 12_288,
				List.of(new GpuInfo("RTX 3060", 12_288), new GpuInfo("RTX 4090", 24_576)),
				List.of("java21", "cuda12"));
		machines.saveAndFlush(new Machine(new MachineId(ws, "desktop"), resources, NOW));
		entityManager.clear();

		Machine loaded = machines.findById(new MachineId(ws, "desktop")).orElseThrow();

		assertThat(loaded.isEnabled()).isTrue();
		assertThat(loaded.getLastSeen()).isEqualTo(NOW);
		assertThat(loaded.getResources()).isEqualTo(resources);
		assertThat(jdbc.queryForObject("SELECT jsonb_array_length(gpus) FROM machine WHERE ws = ?", Integer.class, ws))
				.isEqualTo(2);
		assertThat(jdbc.queryForObject("SELECT gpus->1->>'vramFreeMib' FROM machine WHERE ws = ?", String.class, ws))
				.isEqualTo("24576");
		assertThat(jdbc.queryForObject("SELECT 'cuda12' = ANY(environments) FROM machine WHERE ws = ?", Boolean.class, ws))
				.isTrue();
	}

	@Test
	void sameNameCanExistInDifferentWorkspacesAndListsAreScoped() {
		Long team = workspaces.save(new Workspace("Team", WorkspaceKind.ENTERPRISE)).getId();
		Long solo = workspaces.save(new Workspace("Solo", WorkspaceKind.PERSONAL)).getId();
		MachineResources none = new MachineResources(BigDecimal.ZERO, 0, List.of(), List.of());
		machines.save(new Machine(new MachineId(team, "laptop"), none, NOW));
		machines.save(new Machine(new MachineId(team, "desktop"), none, NOW));
		machines.save(new Machine(new MachineId(solo, "laptop"), none, NOW));
		machines.flush();

		assertThat(machines.findByIdWsOrderByIdNameAsc(team)).extracting(Machine::getName)
				.containsExactly("desktop", "laptop");
		assertThat(machines.findByIdWsOrderByIdNameAsc(solo)).extracting(Machine::getName)
				.containsExactly("laptop");
	}

	@Test
	void persistsDisableAndHeartbeat() {
		Long ws = workspaces.save(new Workspace("Team", WorkspaceKind.ENTERPRISE)).getId();
		Machine machine = machines.save(new Machine(new MachineId(ws, "laptop"),
				new MachineResources(BigDecimal.ONE, 1024, List.of(), List.of()), NOW));
		machine.disable();
		machine.reportResources(new MachineResources(new BigDecimal("3"), 4096, List.of(), List.of("python3")),
				NOW.plus(10, ChronoUnit.SECONDS));
		machines.flush();
		entityManager.clear();

		Machine loaded = machines.findById(new MachineId(ws, "laptop")).orElseThrow();
		assertThat(loaded.isEnabled()).isFalse();
		assertThat(loaded.getLastSeen()).isEqualTo(NOW.plusSeconds(10));
		assertThat(loaded.getResources().ramFreeMib()).isEqualTo(4096);
		assertThat(loaded.getResources().environments()).containsExactly("python3");
	}

}
