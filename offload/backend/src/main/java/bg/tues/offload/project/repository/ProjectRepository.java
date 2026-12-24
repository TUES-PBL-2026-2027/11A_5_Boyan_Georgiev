package bg.tues.offload.project.repository;

import bg.tues.offload.project.domain.Project;
import bg.tues.offload.project.domain.ProjectId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectRepository extends JpaRepository<Project, ProjectId> {

	List<Project> findByIdWsOrderByIdIdAsc(Long ws);

}
