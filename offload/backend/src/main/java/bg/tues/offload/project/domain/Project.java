package bg.tues.offload.project.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Objects;

/** A code base whose files OffLoad sends to machines, as immutable {@link Snapshot}s. */
@Entity
@Table(name = "project")
public class Project {

	@EmbeddedId
	private ProjectId id;

	@Column(nullable = false)
	private String name;

	/** Required by JPA. */
	protected Project() {
	}

	public Project(ProjectId id, String name) {
		this.id = Objects.requireNonNull(id, "id");
		rename(name);
	}

	public void rename(String newName) {
		if (newName == null || newName.isBlank()) {
			throw new IllegalArgumentException("Project name must not be blank");
		}
		this.name = newName.strip();
	}

	public ProjectId getId() {
		return id;
	}

	public Long getWorkspaceId() {
		return id.getWs();
	}

	public String getProjectId() {
		return id.getId();
	}

	public String getName() {
		return name;
	}

}
