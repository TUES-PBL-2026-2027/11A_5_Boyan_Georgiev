package bg.tues.offload.run.repository;

import bg.tues.offload.run.domain.Step;
import bg.tues.offload.run.domain.StepId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StepRepository extends JpaRepository<Step, StepId> {

	List<Step> findByIdWsAndIdRunIdOrderByIdSeqAsc(Long ws, UUID runId);

}
