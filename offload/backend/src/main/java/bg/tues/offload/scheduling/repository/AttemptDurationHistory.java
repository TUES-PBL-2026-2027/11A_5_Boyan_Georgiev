package bg.tues.offload.scheduling.repository;

import bg.tues.offload.scheduling.domain.DurationHistory;
import java.time.Duration;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Reads durations from finished attempts: no extra table is needed, the attempt rows already
 * hold start and end times and the step spec holds the profile. Plain SQL is clearer here
 * than JPA because it is a read-only report over two tables.
 */
@Repository
class AttemptDurationHistory implements DurationHistory {

	private static final String SQL = """
			SELECT (EXTRACT(EPOCH FROM a.ended_at - a.started_at) * 1000)::bigint
			FROM attempt a
			JOIN step s ON (s.ws, s.run_id, s.seq) = (a.ws, a.run_id, a.seq)
			WHERE a.ws = ? AND a.machine_id = ? AND a.state = 'succeeded' AND s.spec->>'profile' = ?
			ORDER BY a.ended_at DESC
			LIMIT ?
			""";

	private final JdbcTemplate jdbc;

	AttemptDurationHistory(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<Duration> successfulDurations(Long ws, String machine, String profile, int limit) {
		return jdbc.queryForList(SQL, Long.class, ws, machine, profile, limit).stream()
				.map(Duration::ofMillis)
				.toList();
	}

}
