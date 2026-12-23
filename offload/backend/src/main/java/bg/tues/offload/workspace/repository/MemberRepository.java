package bg.tues.offload.workspace.repository;

import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.domain.MemberId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberRepository extends JpaRepository<Member, MemberId> {

	/** All members of one workspace, sorted by actor name. */
	List<Member> findByIdWsOrderByIdActorAsc(Long ws);

}
