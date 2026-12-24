package bg.tues.offload.project.web;

import bg.tues.offload.common.web.ApiHeaders;
import bg.tues.offload.project.domain.Project;
import bg.tues.offload.project.domain.Snapshot;
import bg.tues.offload.project.service.ProjectService;
import bg.tues.offload.project.web.ProjectDtos.CreateProjectRequest;
import bg.tues.offload.project.web.ProjectDtos.CreateSnapshotRequest;
import bg.tues.offload.project.web.ProjectDtos.ProjectResponse;
import bg.tues.offload.project.web.ProjectDtos.SnapshotResponse;
import bg.tues.offload.project.web.ProjectDtos.SnapshotSummary;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST API for projects and their snapshots. */
@RestController
@RequestMapping("/api/workspaces/{ws}/projects")
class ProjectController {

	private final ProjectService service;

	ProjectController(ProjectService service) {
		this.service = service;
	}

	@PostMapping
	ResponseEntity<ProjectResponse> create(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@Valid @RequestBody CreateProjectRequest request) {
		Project project = service.createProject(ws, actor, request.id(), request.name());
		return ResponseEntity.created(URI.create("/api/workspaces/%d/projects/%s".formatted(ws, project.getProjectId())))
				.body(ProjectResponse.from(project));
	}

	@GetMapping
	List<ProjectResponse> list(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws) {
		return service.listProjects(ws, actor).stream().map(ProjectResponse::from).toList();
	}

	@GetMapping("/{projectId}")
	ProjectResponse get(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable String projectId) {
		return ProjectResponse.from(service.getProject(ws, actor, projectId));
	}

	@PostMapping("/{projectId}/snapshots")
	ResponseEntity<SnapshotResponse> createSnapshot(@RequestHeader(ApiHeaders.ACTOR) String actor,
			@PathVariable Long ws, @PathVariable String projectId, @Valid @RequestBody CreateSnapshotRequest request) {
		Snapshot snapshot = service.createSnapshot(ws, actor, projectId, request.id(), request.filesByPath());
		return ResponseEntity
				.created(URI.create("/api/workspaces/%d/projects/%s/snapshots/%s"
						.formatted(ws, projectId, snapshot.getId().getId())))
				.body(SnapshotResponse.from(snapshot));
	}

	@GetMapping("/{projectId}/snapshots")
	List<SnapshotSummary> listSnapshots(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable String projectId) {
		return service.listSnapshots(ws, actor, projectId).stream().map(SnapshotSummary::from).toList();
	}

	@GetMapping("/{projectId}/snapshots/{snapshotId}")
	SnapshotResponse getSnapshot(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable String projectId, @PathVariable String snapshotId) {
		return SnapshotResponse.from(service.getSnapshot(ws, actor, projectId, snapshotId));
	}

}
