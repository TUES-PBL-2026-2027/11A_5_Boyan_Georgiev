package bg.tues.offload.workspace.service;

import bg.tues.offload.common.error.ConflictException;
import bg.tues.offload.common.error.ForbiddenException;
import bg.tues.offload.common.error.NotFoundException;
import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.domain.MemberId;
import bg.tues.offload.workspace.domain.Role;
import bg.tues.offload.workspace.domain.Workspace;
import bg.tues.offload.workspace.domain.WorkspaceKind;
import bg.tues.offload.workspace.repository.MemberRepository;
import bg.tues.offload.workspace.repository.WorkspaceRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases for workspaces and their members. {@code actor} is always the identity that
 * performs the action; until real authentication exists it comes from the request.
 */
@Service
public class WorkspaceService {

	private final WorkspaceRepository workspaces;
	private final MemberRepository members;

	public WorkspaceService(WorkspaceRepository workspaces, MemberRepository members) {
		this.workspaces = workspaces;
		this.members = members;
	}

	/** Creates a workspace and makes its creator the owner, both or neither. */
	@Transactional
	public Workspace create(String name, WorkspaceKind kind, String actor) {
		Workspace workspace = workspaces.save(new Workspace(name, kind));
		members.save(new Member(new MemberId(workspace.getId(), actor), Role.OWNER));
		return workspace;
	}

	@Transactional(readOnly = true)
	public Workspace get(Long ws, String actor) {
		requireMember(ws, actor);
		return workspaces.findById(ws).orElseThrow(() -> workspaceNotFound(ws));
	}

	@Transactional(readOnly = true)
	public List<Member> listMembers(Long ws, String actor) {
		requireMember(ws, actor);
		return members.findByIdWsOrderByIdActorAsc(ws);
	}

	@Transactional
	public Member addMember(Long ws, String actor, String newActor, Role role) {
		Member requester = requireMember(ws, actor);
		Workspace workspace = workspaces.findById(ws).orElseThrow(() -> workspaceNotFound(ws));
		if (!workspace.getKind().allowsMoreMembers()) {
			throw new ConflictException("A personal workspace has exactly one member");
		}
		if (!requester.getRole().canGrant(role)) {
			throw new ForbiddenException(
					"Role %s cannot add a member with role %s".formatted(requester.getRole(), role));
		}
		MemberId newId = new MemberId(ws, newActor);
		if (members.existsById(newId)) {
			throw new ConflictException("'%s' is already a member of workspace %d".formatted(newId.getActor(), ws));
		}
		return members.save(new Member(newId, role));
	}

	/**
	 * Returns the actor's membership, used by every feature that works inside a workspace.
	 * Access control comes before revealing whether something exists (engineering.md):
	 * a missing workspace and a workspace the actor is not part of give the same 404.
	 */
	@Transactional(readOnly = true)
	public Member requireMember(Long ws, String actor) {
		return members.findById(new MemberId(ws, actor)).orElseThrow(() -> workspaceNotFound(ws));
	}

	private static NotFoundException workspaceNotFound(Long ws) {
		return new NotFoundException("Workspace %d not found".formatted(ws));
	}

}
