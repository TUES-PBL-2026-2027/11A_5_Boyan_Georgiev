package bg.tues.offload.machine.repository;

import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.MachineId;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface MachineRepository extends JpaRepository<Machine, MachineId> {

	/** All machines of one workspace, sorted by name. */
	List<Machine> findByIdWsOrderByIdNameAsc(Long ws);

	/** Locks the machine's row, so only one request at a time can fill its slot. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from Machine m where m.id = :id")
	Optional<Machine> findLocked(MachineId id);

}
