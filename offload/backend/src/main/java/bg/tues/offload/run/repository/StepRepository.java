package bg.tues.offload.run.repository;

import bg.tues.offload.run.domain.Step;
import bg.tues.offload.run.domain.StepId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.NativeQuery;

public interface StepRepository extends JpaRepository<Step, StepId> {

	List<Step> findByIdWsAndIdRunIdOrderByIdSeqAsc(Long ws, UUID runId);

	/** Steps of several runs in one query, for lists. */
	List<Step> findByIdWsAndIdRunIdIn(Long ws, Collection<UUID> runIds);

	/**
	 * The queue of one machine: approved, not cancelled, prerequisites done, not running and
	 * with an attempt left. First approved, first served.
	 */
	@NativeQuery("""
			SELECT s.* FROM step s JOIN run r ON (r.ws, r.id) = (s.ws, s.run_id)
			WHERE s.ws = :ws AND s.machine_id = :machine
			  AND r.approved_at IS NOT NULL AND r.cancel_requested_at IS NULL
			  AND s.attempts_allowed > (SELECT count(*) FROM attempt a
			      WHERE (a.ws, a.run_id, a.seq) = (s.ws, s.run_id, s.seq))
			  AND NOT EXISTS (SELECT 1 FROM attempt a
			      WHERE (a.ws, a.run_id, a.seq) = (s.ws, s.run_id, s.seq) AND a.state IN ('active', 'succeeded'))
			  AND NOT EXISTS (SELECT 1 FROM dependency d
			      WHERE (d.ws, d.run_id, d.seq) = (s.ws, s.run_id, s.seq)
			        AND NOT EXISTS (SELECT 1 FROM attempt a
			            WHERE (a.ws, a.run_id, a.seq) = (d.ws, d.run_id, d.requires_seq) AND a.state = 'succeeded'))
			ORDER BY r.approved_at, r.created_at, s.run_id, s.seq
			""")
	List<Step> findQueue(Long ws, String machine);

}
