package bg.tues.offload.project.repository;

import bg.tues.offload.project.domain.Snapshot;
import bg.tues.offload.project.domain.SnapshotId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SnapshotRepository extends JpaRepository<Snapshot, SnapshotId> {

	List<Snapshot> findByIdWsAndIdProjectIdOrderByCreatedAtDesc(Long ws, String projectId);

}
