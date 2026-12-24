package bg.tues.offload.scheduling.repository;

import static org.assertj.core.api.Assertions.assertThat;

import bg.tues.offload.TestcontainersConfiguration;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** The duration query against real attempt rows (inserted active, then finished, as the trigger requires). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ TestcontainersConfiguration.class, AttemptDurationHistory.class })
class AttemptDurationHistoryTests {

	@Autowired
	private AttemptDurationHistory history;

	@Autowired
	private JdbcTemplate jdbc;

	private Long ws;

	private UUID run;

	@BeforeEach
	void setUp() {
		ws = jdbc.queryForObject("INSERT INTO workspace (name, kind) VALUES ('Team', 'enterprise') RETURNING id",
				Long.class);
		jdbc.update("INSERT INTO member VALUES (?, 'maria', 'operator')", ws);
		jdbc.update("INSERT INTO machine (ws, id, last_seen, cpu_free, ram_free_mib) VALUES (?, 'gpu', now(), 4, 1024)", ws);
		jdbc.update("INSERT INTO machine (ws, id, last_seen, cpu_free, ram_free_mib) VALUES (?, 'cpu', now(), 4, 1024)", ws);
		jdbc.update("INSERT INTO project VALUES (?, 'vision', 'Vision')", ws);
		jdbc.update("INSERT INTO snapshot (ws, project_id, id) VALUES (?, 'vision', 'S1')", ws);
		run = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO run (ws, id, project_id, snapshot_id, requested_by, request_key, goal, result_mode,
				                 approved_by, approved_at)
				VALUES (?, ?, 'vision', 'S1', 'maria', gen_random_uuid(), 'g', 'artifacts', 'maria', now())""", ws, run);
	}

	@Test
	void returnsSucceededDurationsOfTheProfileOnTheMachineNewestFirst() {
		step(1, "gpu", "eval-v1");
		step(2, "gpu", "eval-v1");
		step(3, "gpu", "train-v1");
		step(4, "cpu", "eval-v1");
		step(5, "gpu", "eval-v1");
		attempt(1, 1, "gpu", "succeeded", "2026-12-20T10:00:00Z", 300);
		attempt(2, 1, "gpu", "succeeded", "2026-12-21T10:00:00Z", 420);
		attempt(3, 1, "gpu", "succeeded", "2026-12-22T10:00:00Z", 999);
		attempt(4, 1, "cpu", "succeeded", "2026-12-22T10:00:00Z", 888);
		attempt(5, 1, "gpu", "failed", "2026-12-23T10:00:00Z", 5);

		assertThat(history.successfulDurations(ws, "gpu", "eval-v1", 20))
				.containsExactly(Duration.ofSeconds(420), Duration.ofSeconds(300));
		assertThat(history.successfulDurations(ws, "gpu", "eval-v1", 1)).containsExactly(Duration.ofSeconds(420));
		assertThat(history.successfulDurations(ws, "gpu", "unknown", 20)).isEmpty();
	}

	private void step(int seq, String machine, String profile) {
		jdbc.update("INSERT INTO step VALUES (?, ?, ?, ?, 'process', jsonb_build_object('profile', ?::text))",
				ws, run, seq, machine, profile);
	}

	private void attempt(int seq, int no, String machine, String finalState, String startedAt, long seconds) {
		jdbc.update("""
				INSERT INTO attempt (ws, run_id, seq, no, machine_id, started_at, lease_until)
				VALUES (?, ?, ?, ?, ?, ?::timestamptz, ?::timestamptz + interval '1 hour')""",
				ws, run, seq, no, machine, startedAt, startedAt);
		jdbc.update("""
				UPDATE attempt SET state = ?, ended_at = started_at + make_interval(secs => ?)
				WHERE ws = ? AND run_id = ? AND seq = ? AND no = ?""", finalState, seconds, ws, run, seq, no);
	}

}
