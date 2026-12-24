package bg.tues.offload.run.repository;

import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.RunId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RunRepository extends JpaRepository<Run, RunId> {

	/** The run created earlier for the same request, if the client is retrying. */
	Optional<Run> findByIdWsAndRequestedByAndRequestKey(Long ws, String requestedBy, UUID requestKey);

	List<Run> findByIdWsOrderByCreatedAtDesc(Long ws);

}
