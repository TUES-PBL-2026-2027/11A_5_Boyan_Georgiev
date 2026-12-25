package bg.tues.offload.run.domain;

import bg.tues.offload.project.domain.ProjectPath;
import bg.tues.offload.project.domain.Sha256;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Objects;

/** A named output of one attempt. The bytes are an object, found by their SHA-256. */
@Entity
@Table(name = "result")
public class Result {

	@EmbeddedId
	private ResultId id;

	@Column(nullable = false, updatable = false)
	private ResultKind kind;

	@Column(nullable = false, updatable = false)
	private String sha;

	/** Required by JPA. */
	protected Result() {
	}

	public Result(AttemptId attempt, String name, ResultKind kind, String sha) {
		this.id = new ResultId(attempt, ProjectPath.requireRelative(name));
		this.kind = Objects.requireNonNull(kind, "kind");
		this.sha = Sha256.require(sha);
	}

	public ResultId getId() {
		return id;
	}

	public String getName() {
		return id.getName();
	}

	public ResultKind getKind() {
		return kind;
	}

	public String getSha() {
		return sha;
	}

}
