package bg.tues.offload.workspace.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/**
 * Composite primary key of {@code member}: the same actor can belong to several
 * workspaces, so a member is identified by the pair (workspace, actor).
 */
@Embeddable
public class MemberId implements Serializable {

	@Column(name = "ws")
	private Long ws;

	@Column(name = "actor")
	private String actor;

	/** Required by JPA. */
	protected MemberId() {
	}

	public MemberId(Long ws, String actor) {
		this.ws = Objects.requireNonNull(ws, "ws");
		if (actor == null || actor.isBlank()) {
			throw new IllegalArgumentException("Actor must not be blank");
		}
		this.actor = actor.strip();
	}

	public Long getWs() {
		return ws;
	}

	public String getActor() {
		return actor;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof MemberId that && Objects.equals(ws, that.ws) && Objects.equals(actor, that.actor);
	}

	@Override
	public int hashCode() {
		return Objects.hash(ws, actor);
	}

	@Override
	public String toString() {
		return ws + "/" + actor;
	}

}
