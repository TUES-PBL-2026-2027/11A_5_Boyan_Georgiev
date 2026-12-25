package bg.tues.offload.run.domain;

import bg.tues.offload.project.domain.ProjectId;
import bg.tues.offload.project.domain.SnapshotId;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A delegated task: "run these steps on this snapshot". A run starts as a proposal and
 * nothing may execute until a human approves it (product rule: the human always approves
 * before start). The database trigger {@code check_dispatch} enforces the same rule again.
 */
@Entity
@Table(name = "run")
public class Run {

	@EmbeddedId
	private RunId id;

	@Column(name = "project_id", nullable = false, updatable = false)
	private String projectId;

	@Column(name = "snapshot_id", nullable = false, updatable = false)
	private String snapshotId;

	@Column(name = "requested_by", nullable = false, updatable = false)
	private String requestedBy;

	/** Chosen by the client; the same key again means "the same request", not a new run. */
	@Column(name = "request_key", nullable = false, updatable = false)
	private UUID requestKey;

	@Column(nullable = false, updatable = false)
	private String goal;

	@Column(name = "result_mode", nullable = false, updatable = false)
	private ResultMode resultMode;

	@Column(name = "approved_by")
	private String approvedBy;

	@Column(name = "approved_at")
	private Instant approvedAt;

	@Column(name = "cancel_requested_by")
	private String cancelRequestedBy;

	@Column(name = "cancel_requested_at")
	private Instant cancelRequestedAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	/** Required by JPA. */
	protected Run() {
	}

	public Run(RunId id, SnapshotId snapshot, String requestedBy, UUID requestKey, String goal, ResultMode resultMode,
			Instant createdAt) {
		this.id = Objects.requireNonNull(id, "id");
		Objects.requireNonNull(snapshot, "snapshot");
		if (!snapshot.getWs().equals(id.getWs())) {
			throw new IllegalArgumentException("A run can only use a snapshot of its own workspace");
		}
		if (requestedBy == null || requestedBy.isBlank()) {
			throw new IllegalArgumentException("requestedBy must not be blank");
		}
		if (goal == null || goal.isBlank()) {
			throw new IllegalArgumentException("Goal must not be blank");
		}
		this.projectId = snapshot.getProjectId();
		this.snapshotId = snapshot.getId();
		this.requestedBy = requestedBy.strip();
		this.requestKey = Objects.requireNonNull(requestKey, "requestKey");
		this.goal = goal.strip();
		this.resultMode = Objects.requireNonNull(resultMode, "resultMode");
		this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
	}

	/**
	 * Records the human approval. It happens once and is never undone; approving twice is
	 * an error rather than a silent no-op, so a stale screen cannot "re-approve" a changed plan.
	 */
	public void approve(String actor, Instant at) {
		if (isApproved()) {
			throw new IllegalStateException("Run %s was already approved by %s".formatted(id.getId(), approvedBy));
		}
		if (isCancelRequested()) {
			throw new IllegalStateException("Run %s was cancelled".formatted(id.getId()));
		}
		if (actor == null || actor.isBlank()) {
			throw new IllegalArgumentException("Approver must not be blank");
		}
		if (at.isBefore(createdAt)) {
			throw new IllegalArgumentException("A run cannot be approved before it was created");
		}
		this.approvedBy = actor.strip();
		this.approvedAt = at;
	}

	public boolean isApproved() {
		return approvedAt != null;
	}

	/**
	 * Records that someone wants the run stopped. No new step starts after this. A step that is
	 * already running counts as cancelled only when its machine confirms it. Repeating is harmless.
	 */
	public void requestCancel(String actor, Instant at) {
		if (!isCancelRequested()) {
			this.cancelRequestedBy = Objects.requireNonNull(actor, "actor");
			this.cancelRequestedAt = Objects.requireNonNull(at, "at");
		}
	}

	public boolean isCancelRequested() {
		return cancelRequestedAt != null;
	}

	public RunId getId() {
		return id;
	}

	public Long getWorkspaceId() {
		return id.getWs();
	}

	public SnapshotId getSnapshot() {
		return new SnapshotId(new ProjectId(id.getWs(), projectId), snapshotId);
	}

	public String getRequestedBy() {
		return requestedBy;
	}

	public UUID getRequestKey() {
		return requestKey;
	}

	public String getGoal() {
		return goal;
	}

	public ResultMode getResultMode() {
		return resultMode;
	}

	public String getApprovedBy() {
		return approvedBy;
	}

	public Instant getApprovedAt() {
		return approvedAt;
	}

	public String getCancelRequestedBy() {
		return cancelRequestedBy;
	}

	public Instant getCancelRequestedAt() {
		return cancelRequestedAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
