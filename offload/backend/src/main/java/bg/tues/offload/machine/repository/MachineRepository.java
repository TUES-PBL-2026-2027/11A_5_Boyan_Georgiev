package bg.tues.offload.machine.repository;

import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.MachineId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MachineRepository extends JpaRepository<Machine, MachineId> {

	/** All machines of one workspace, sorted by name. */
	List<Machine> findByIdWsOrderByIdNameAsc(Long ws);

}
