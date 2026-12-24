package bg.tues.offload.project.repository;

import bg.tues.offload.project.domain.ObjectRef;
import bg.tues.offload.project.domain.ObjectRefId;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ObjectRefRepository extends JpaRepository<ObjectRef, ObjectRefId> {

	/** Which of these hashes are registered in the workspace; used to validate a snapshot in one query. */
	@Query("select o.id.sha from ObjectRef o where o.id.ws = :ws and o.id.sha in :shas")
	List<String> findExistingShas(Long ws, Collection<String> shas);

	boolean existsByLocatorAndIdWs(String locator, Long ws);

}
