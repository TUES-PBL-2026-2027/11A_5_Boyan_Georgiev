package bg.tues.offload.project.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/**
 * Composite primary key of {@code project}: (workspace, id). The id is a short name chosen
 * by the user, such as "vision", unique inside the workspace and used in URLs.
 */
@Embeddable
public class ProjectId implements Serializable {

	@Column(name = "ws")
	private Long ws;

	@Column(name = "id")
	private String id;

	/** Required by JPA. */
	protected ProjectId() {
	}

	public ProjectId(Long ws, String id) {
		this.ws = Objects.requireNonNull(ws, "ws");
		if (id == null || id.isBlank()) {
			throw new IllegalArgumentException("Project id must not be blank");
		}
		this.id = id.strip();
	}

	public Long getWs() {
		return ws;
	}

	public String getId() {
		return id;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof ProjectId that && Objects.equals(ws, that.ws) && Objects.equals(id, that.id);
	}

	@Override
	public int hashCode() {
		return Objects.hash(ws, id);
	}

	@Override
	public String toString() {
		return ws + "/" + id;
	}

}
