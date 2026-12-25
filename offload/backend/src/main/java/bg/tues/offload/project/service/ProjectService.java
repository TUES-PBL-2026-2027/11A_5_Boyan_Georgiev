package bg.tues.offload.project.service;

import bg.tues.offload.common.error.ConflictException;
import bg.tues.offload.common.error.ForbiddenException;
import bg.tues.offload.common.error.NotFoundException;
import bg.tues.offload.common.error.UnprocessableException;
import bg.tues.offload.project.domain.ObjectRef;
import bg.tues.offload.project.domain.ObjectRefId;
import bg.tues.offload.project.domain.Project;
import bg.tues.offload.project.domain.ProjectId;
import bg.tues.offload.project.domain.Snapshot;
import bg.tues.offload.project.domain.SnapshotId;
import bg.tues.offload.project.repository.ObjectRefRepository;
import bg.tues.offload.project.repository.ProjectRepository;
import bg.tues.offload.project.repository.SnapshotRepository;
import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.service.WorkspaceService;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases for projects, content-addressed objects and snapshots. The order of a typical
 * client is: register the objects (file contents), then create a snapshot that lists them.
 */
@Service
public class ProjectService {

	private final ProjectRepository projects;
	private final ObjectRefRepository objects;
	private final SnapshotRepository snapshots;
	private final WorkspaceService workspaces;
	private final ObjectStore store;
	private final Clock clock;

	public ProjectService(ProjectRepository projects, ObjectRefRepository objects, SnapshotRepository snapshots,
			WorkspaceService workspaces, ObjectStore store, Clock clock) {
		this.projects = projects;
		this.objects = objects;
		this.snapshots = snapshots;
		this.workspaces = workspaces;
		this.store = store;
		this.clock = clock;
	}

	@Transactional
	public Project createProject(Long ws, String actor, String id, String name) {
		Member member = workspaces.requireMember(ws, actor);
		if (!member.getRole().canManageProjects()) {
			throw new ForbiddenException("Role %s cannot create projects".formatted(member.getRole()));
		}
		ProjectId projectId = new ProjectId(ws, id);
		if (projects.existsById(projectId)) {
			throw new ConflictException("Project '%s' already exists".formatted(projectId.getId()));
		}
		return projects.save(new Project(projectId, name));
	}

	@Transactional(readOnly = true)
	public List<Project> listProjects(Long ws, String actor) {
		workspaces.requireMember(ws, actor);
		return projects.findByIdWsOrderByIdIdAsc(ws);
	}

	@Transactional(readOnly = true)
	public Project getProject(Long ws, String actor, String id) {
		workspaces.requireMember(ws, actor);
		return findProject(new ProjectId(ws, id));
	}

	/**
	 * Registers file content by its hash. Idempotent: the same hash and size again returns the
	 * existing object, so a client can safely retry after a lost response.
	 */
	@Transactional
	public ObjectRegistration registerObject(Long ws, String actor, String sha, long byteCount, String locator) {
		workspaces.requireMember(ws, actor);
		ObjectRefId id = new ObjectRefId(ws, sha);
		var existing = objects.findById(id);
		if (existing.isPresent()) {
			if (!existing.get().describesSameBytes(byteCount)) {
				throw new ConflictException("Object %s is already registered with %d bytes"
						.formatted(sha, existing.get().getByteCount()));
			}
			return new ObjectRegistration(existing.get(), false);
		}
		ObjectRef object = new ObjectRef(id, byteCount, locator);
		if (objects.existsByLocatorAndIdWs(object.getLocator(), ws)) {
			throw new ConflictException("Locator '%s' already belongs to another object".formatted(object.getLocator()));
		}
		return new ObjectRegistration(objects.save(object), true);
	}

	@Transactional(readOnly = true)
	public ObjectRef getObject(Long ws, String actor, String sha) {
		workspaces.requireMember(ws, actor);
		return objects.findById(new ObjectRefId(ws, sha))
				.orElseThrow(() -> new NotFoundException("Object %s not found".formatted(sha)));
	}

	/**
	 * Receives the bytes of an object and registers it. The upload is rejected if the bytes do
	 * not match the hash. Not transactional on purpose: a slow upload must not hold a database
	 * connection. If registration fails, a verified file without a row is harmless.
	 */
	public ObjectRef uploadObject(Long ws, String actor, String sha, InputStream content) throws IOException {
		workspaces.requireMember(ws, actor);
		ObjectRefId id = new ObjectRefId(ws, sha);
		long bytes = store.store(ws, sha, content);
		var existing = objects.findById(id);
		if (existing.isPresent()) {
			if (!existing.get().describesSameBytes(bytes)) {
				throw new ConflictException("Object %s is already registered with %d bytes"
						.formatted(sha, existing.get().getByteCount()));
			}
			return existing.get();
		}
		return objects.save(new ObjectRef(id, bytes, "coordinator:" + sha));
	}

	/** The stored bytes of an object. The database decides what a workspace owns, not the folder. */
	public Path getObjectContent(Long ws, String actor, String sha) {
		getObject(ws, actor, sha);
		return store.find(ws, sha).orElseThrow(
				() -> new NotFoundException("The content of object %s is not on the coordinator".formatted(sha)));
	}

	/** Which of these hashes still have to be uploaded, so that unchanged files are never sent twice. */
	public List<String> findMissingContent(Long ws, String actor, Collection<String> shas) {
		workspaces.requireMember(ws, actor);
		if (shas.isEmpty()) {
			return List.of();
		}
		Set<String> registered = new HashSet<>(objects.findExistingShas(ws, shas));
		return shas.stream().distinct()
				.filter(sha -> !registered.contains(sha) || store.find(ws, sha).isEmpty()).toList();
	}

	/** Are all files of the snapshot here, so that the computer that sent it is no longer needed? */
	public boolean hasAllContent(Snapshot snapshot) {
		return snapshot.getFiles().values().stream().allMatch(sha -> store.find(snapshot.getId().getWs(), sha).isPresent());
	}

	/** Creates an immutable snapshot. Every file must point to an object registered in this workspace. */
	@Transactional
	public Snapshot createSnapshot(Long ws, String actor, String projectId, String snapshotId,
			Map<String, String> files) {
		workspaces.requireMember(ws, actor);
		Project project = findProject(new ProjectId(ws, projectId));
		Snapshot snapshot = new Snapshot(new SnapshotId(project.getId(), snapshotId), files, clock.instant());
		if (snapshots.existsById(snapshot.getId())) {
			throw new ConflictException("Snapshot '%s' already exists; snapshots never change"
					.formatted(snapshot.getId().getId()));
		}
		Set<String> missing = new HashSet<>(snapshot.getFiles().values());
		missing.removeAll(objects.findExistingShas(ws, missing));
		if (!missing.isEmpty()) {
			throw new UnprocessableException("Unknown objects, register them first: " + missing.stream().sorted().toList());
		}
		return snapshots.save(snapshot);
	}

	@Transactional(readOnly = true)
	public List<Snapshot> listSnapshots(Long ws, String actor, String projectId) {
		workspaces.requireMember(ws, actor);
		findProject(new ProjectId(ws, projectId));
		return snapshots.findByIdWsAndIdProjectIdOrderByCreatedAtDesc(ws, projectId);
	}

	@Transactional(readOnly = true)
	public Snapshot getSnapshot(Long ws, String actor, String projectId, String snapshotId) {
		workspaces.requireMember(ws, actor);
		return findSnapshot(new SnapshotId(new ProjectId(ws, projectId), snapshotId));
	}

	/** For other modules (runs) that already checked membership. */
	@Transactional(readOnly = true)
	public Snapshot findSnapshot(SnapshotId id) {
		return snapshots.findById(id).orElseThrow(
				() -> new NotFoundException("Snapshot '%s' of project '%s' not found".formatted(id.getId(), id.getProjectId())));
	}

	private Project findProject(ProjectId id) {
		return projects.findById(id)
				.orElseThrow(() -> new NotFoundException("Project '%s' not found".formatted(id.getId())));
	}

}
