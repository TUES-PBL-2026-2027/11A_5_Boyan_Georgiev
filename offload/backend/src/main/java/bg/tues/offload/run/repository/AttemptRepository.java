package bg.tues.offload.run.repository;

import bg.tues.offload.run.domain.Attempt;
import bg.tues.offload.run.domain.AttemptId;
import bg.tues.offload.run.domain.AttemptState;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AttemptRepository extends JpaRepository<Attempt, AttemptId> {

	List<Attempt> findByIdWsAndIdRunIdOrderByIdSeqAscIdNoAsc(Long ws, UUID runId);

	/** Attempts of several runs in one query, for lists. */
	List<Attempt> findByIdWsAndIdRunIdIn(Long ws, Collection<UUID> runIds);

	int countByIdWsAndIdRunIdAndIdSeq(Long ws, UUID runId, int seq);

	Optional<Attempt> findByIdWsAndMachineAndClaimKey(Long ws, String machine, UUID claimKey);

	/** Is this content part of the step the machine holds now: its project files or results it depends on? */
	@Query(nativeQuery = true, value = """
			SELECT EXISTS (SELECT 1 FROM attempt a JOIN run r ON (r.ws,r.id)=(a.ws,a.run_id)
			WHERE a.ws=:ws AND a.machine_id=:machine AND a.state='active' AND (
				EXISTS (SELECT 1 FROM snapshot_file f WHERE f.sha=:sha
					AND (f.ws,f.project_id,f.snapshot_id)=(r.ws,r.project_id,r.snapshot_id))
				OR EXISTS (SELECT 1 FROM dependency d
					JOIN attempt w ON (w.ws,w.run_id,w.seq)=(d.ws,d.run_id,d.requires_seq) AND w.state='succeeded'
					JOIN result x ON (x.ws,x.run_id,x.seq,x.no)=(w.ws,w.run_id,w.seq,w.no)
					WHERE x.sha=:sha AND (d.ws,d.run_id,d.seq)=(a.ws,a.run_id,a.seq))))""")
	boolean isNeededNow(Long ws, String machine, String sha);

	/** At most one because of the index {@code one_slot_per_worker}. */
	Optional<Attempt> findByIdWsAndMachineAndState(Long ws, String machine, AttemptState state);

}
