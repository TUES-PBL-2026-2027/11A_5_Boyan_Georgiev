package bg.tues.offload.run.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Composite primary key of {@code run}: (workspace, UUID). */
@Embeddable
public class RunId implements Serializable {

	@Column(name = "ws")
	private Long ws;

	@Column(name = "id")
	private UUID id;

	/** Required by JPA. */
	protected RunId() {
	}

	public RunId(Long ws, UUID id) {
		this.ws = Objects.requireNonNull(ws, "ws");
		this.id = Objects.requireNonNull(id, "id");
	}

	public Long getWs() {
		return ws;
	}

	public UUID getId() {
		return id;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof RunId that && Objects.equals(ws, that.ws) && Objects.equals(id, that.id);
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
