package bg.tues.offload.workspace.web;

import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.domain.Role;
import bg.tues.offload.workspace.domain.Workspace;
import bg.tues.offload.workspace.domain.WorkspaceKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request and response bodies of the workspace API. Entities never leave the service layer
 * as JSON, so the database model can change without breaking API clients.
 */
final class WorkspaceDtos {

	private WorkspaceDtos() {
	}

	record CreateWorkspaceRequest(
			@NotBlank @Size(max = 200) String name,
			@NotNull WorkspaceKind kind) {
	}

	record AddMemberRequest(
			@NotBlank @Size(max = 200) String actor,
			@NotNull Role role) {
	}

	record WorkspaceResponse(Long id, String name, WorkspaceKind kind) {

		static WorkspaceResponse from(Workspace workspace) {
			return new WorkspaceResponse(workspace.getId(), workspace.getName(), workspace.getKind());
		}

	}

	record MemberResponse(String actor, Role role) {

		static MemberResponse from(Member member) {
			return new MemberResponse(member.getActor(), member.getRole());
		}

	}

}
