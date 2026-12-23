package bg.tues.offload;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** Checks that Flyway builds the Phase 1 schema in a real PostgreSQL (Testcontainers). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class FlywayMigrationTests {

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void createsAllPhaseOneTables() {
		List<String> tables = jdbc.queryForList("""
				SELECT table_name FROM information_schema.tables
				WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
				  AND table_name <> 'flyway_schema_history'
				""", String.class);

		assertThat(tables).containsExactlyInAnyOrder(
				"workspace", "member", "machine", "project", "sync_rule", "object_ref",
				"snapshot", "snapshot_file", "run", "step", "dependency", "attempt", "result");
	}

	@Test
	void installsApprovalTriggerOnAttempt() {
		Integer triggers = jdbc.queryForObject("""
				SELECT count(*) FROM information_schema.triggers
				WHERE event_object_table = 'attempt' AND trigger_name = 'approved_dispatch'
				""", Integer.class);

		assertThat(triggers).isEqualTo(1);
	}

}
