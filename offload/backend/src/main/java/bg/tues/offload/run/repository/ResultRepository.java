package bg.tues.offload.run.repository;

import bg.tues.offload.run.domain.Result;
import bg.tues.offload.run.domain.ResultId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResultRepository extends JpaRepository<Result, ResultId> {

	List<Result> findByIdWsAndIdRunIdOrderByIdSeqAscIdNoAscIdNameAsc(Long ws, UUID runId);

}
