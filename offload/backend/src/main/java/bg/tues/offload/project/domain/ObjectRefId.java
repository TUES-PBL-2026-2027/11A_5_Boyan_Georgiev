package bg.tues.offload.project.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/** Composite primary key of {@code object_ref}: (workspace, SHA-256). */
@Embeddable
public class ObjectRefId implements Serializable {

	@Column(name = "ws")
	private Long ws;

	@Column(name = "sha")
	private String sha;

	/** Required by JPA. */
	protected ObjectRefId() {
	}

	public ObjectRefId(Long ws, String sha) {
		this.ws = Objects.requireNonNull(ws, "ws");
		this.sha = Sha256.require(sha);
	}

	public Long getWs() {
		return ws;
	}

	public String getSha() {
		return sha;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof ObjectRefId that && Objects.equals(ws, that.ws) && Objects.equals(sha, that.sha);
	}

	@Override
	public int hashCode() {
		return Objects.hash(ws, sha);
	}

}
