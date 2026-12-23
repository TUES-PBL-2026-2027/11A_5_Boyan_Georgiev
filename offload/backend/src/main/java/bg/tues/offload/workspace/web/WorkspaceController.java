package bg.tues.offload.workspace.web;

import bg.tues.offload.common.web.ApiHeaders;
import bg.tues.offload.workspace.domain.Workspace;
import bg.tues.offload.workspace.service.WorkspaceService;
import bg.tues.offload.workspace.web.WorkspaceDtos.AddMemberRequest;
import bg.tues.offload.workspace.web.WorkspaceDtos.CreateWorkspaceRequest;
import bg.tues.offload.workspace.web.WorkspaceDtos.MemberResponse;
import bg.tues.offload.workspace.web.WorkspaceDtos.WorkspaceResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API for workspaces and members. The {@code X-Actor} header names who is acting.
 * It is a deliberate Phase 2 simplification until real authentication exists.
 */
@RestController
@RequestMapping("/api/workspaces")
class WorkspaceController {

	private final WorkspaceService service;

	WorkspaceController(WorkspaceService service) {
		this.service = service;
	}

	@PostMapping
	ResponseEntity<WorkspaceResponse> create(@RequestHeader(ApiHeaders.ACTOR) String actor,
			@Valid @RequestBody CreateWorkspaceRequest request) {
		Workspace workspace = service.create(request.name(), request.kind(), actor);
		return ResponseEntity.created(URI.create("/api/workspaces/" + workspace.getId()))
				.body(WorkspaceResponse.from(workspace));
	}

	@GetMapping("/{ws}")
	WorkspaceResponse get(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws) {
		return WorkspaceResponse.from(service.get(ws, actor));
	}

	@GetMapping("/{ws}/members")
	List<MemberResponse> listMembers(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws) {
		return service.listMembers(ws, actor).stream().map(MemberResponse::from).toList();
	}

	@PostMapping("/{ws}/members")
	@ResponseStatus(HttpStatus.CREATED)
	MemberResponse addMember(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@Valid @RequestBody AddMemberRequest request) {
		return MemberResponse.from(service.addMember(ws, actor, request.actor(), request.role()));
	}

}
