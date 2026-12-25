package bg.tues.offload.run.repository;

import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.RunId;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface RunRepository extends JpaRepository<Run, RunId> {

	/** The run created earlier for the same request, if the client is retrying. */
	Optional<Run> findByIdWsAndRequestedByAndRequestKey(Long ws, String requestedBy, UUID requestKey);

	List<Run> findByIdWsOrderByCreatedAtDesc(Long ws);

	/**
	 * Loads the run and keeps its row locked until the transaction ends. Starting, cancelling and
	 * finishing a step all take this lock, so they can never interleave.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from Run r where r.id = :id")
	Optional<Run> findLocked(RunId id);

}
