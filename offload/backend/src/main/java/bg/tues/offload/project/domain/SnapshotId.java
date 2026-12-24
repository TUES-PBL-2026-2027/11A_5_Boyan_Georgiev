package bg.tues.offload.project.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/** Composite primary key of {@code snapshot}: (workspace, project, snapshot id such as "S17"). */
@Embeddable
public class SnapshotId implements Serializable {

	@Column(name = "ws")
	private Long ws;

	@Column(name = "project_id")
	private String projectId;

	@Column(name = "id")
	private String id;

	/** Required by JPA. */
	protected SnapshotId() {
	}

	public SnapshotId(ProjectId project, String id) {
		Objects.requireNonNull(project, "project");
		if (id == null || id.isBlank()) {
			throw new IllegalArgumentException("Snapshot id must not be blank");
		}
		this.ws = project.getWs();
		this.projectId = project.getId();
		this.id = id.strip();
	}

	public Long getWs() {
		return ws;
	}

	public String getProjectId() {
		return projectId;
	}

	public String getId() {
		return id;
	}

	public ProjectId getProject() {
		return new ProjectId(ws, projectId);
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof SnapshotId that && Objects.equals(ws, that.ws)
				&& Objects.equals(projectId, that.projectId) && Objects.equals(id, that.id);
	}

	@Override
	public int hashCode() {
		return Objects.hash(ws, projectId, id);
	}

	@Override
	public String toString() {
		return ws + "/" + projectId + "@" + id;
	}

}
