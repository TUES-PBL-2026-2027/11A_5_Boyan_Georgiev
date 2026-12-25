package bg.tues.offload.run.repository;

import bg.tues.offload.run.domain.Attempt;
import bg.tues.offload.run.domain.AttemptId;
import bg.tues.offload.run.domain.AttemptState;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttemptRepository extends JpaRepository<Attempt, AttemptId> {

	List<Attempt> findByIdWsAndIdRunIdOrderByIdSeqAscIdNoAsc(Long ws, UUID runId);

	/** Attempts of several runs in one query, for lists. */
	List<Attempt> findByIdWsAndIdRunIdIn(Long ws, Collection<UUID> runIds);

	int countByIdWsAndIdRunIdAndIdSeq(Long ws, UUID runId, int seq);

	Optional<Attempt> findByIdWsAndMachineAndClaimKey(Long ws, String machine, UUID claimKey);

	/** At most one because of the index {@code one_slot_per_worker}. */
	Optional<Attempt> findByIdWsAndMachineAndState(Long ws, String machine, AttemptState state);

}
