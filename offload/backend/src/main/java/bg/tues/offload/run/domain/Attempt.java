package bg.tues.offload.run.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One try to execute a step. A retry is a new attempt, so history is never overwritten.
 * The lease only says until when we trust that the machine is reachable. When it runs out
 * the attempt stays ACTIVE: losing the connection does not mean that the work stopped.
 */
@Entity
@Table(name = "attempt")
public class Attempt {

	@EmbeddedId
	private AttemptId id;

	@Column(name = "machine_id", nullable = false, updatable = false)
	private String machine;

	@Column(name = "claim_key", nullable = false, updatable = false)
	private UUID claimKey;

	@Column(nullable = false)
	private AttemptState state;

	@Column(name = "started_at", nullable = false, updatable = false)
	private Instant startedAt;

	@Column(name = "lease_until", nullable = false)
	private Instant leaseUntil;

	@Column(name = "ended_at")
	private Instant endedAt;

	@Column(name = "exit_code")
	private Integer exitCode;

	private String detail;

	/** Required by JPA. */
	protected Attempt() {
	}

	public Attempt(AttemptId id, String machine, UUID claimKey, Instant startedAt, Instant leaseUntil) {
		this.id = Objects.requireNonNull(id, "id");
		this.machine = Objects.requireNonNull(machine, "machine");
		this.claimKey = Objects.requireNonNull(claimKey, "claimKey");
		this.startedAt = Objects.requireNonNull(startedAt, "startedAt");
		if (!leaseUntil.isAfter(startedAt)) {
			throw new IllegalArgumentException("A lease must end after the attempt starts");
		}
		this.leaseUntil = leaseUntil;
		this.state = AttemptState.ACTIVE;
	}

	/** The machine is still there. Also works after a lost connection, which then simply ends. */
	public void renewLease(Instant until) {
		requireActive();
		if (until.isAfter(leaseUntil)) {
			leaseUntil = until;
		}
	}

	/** Closes the attempt for good. */
	public void finish(AttemptState finalState, Integer code, String explanation, Instant at) {
		requireActive();
		if (finalState == AttemptState.ACTIVE) {
			throw new IllegalArgumentException("ACTIVE is not a final state");
		}
		state = finalState;
		exitCode = code;
		detail = explanation;
		endedAt = at.isBefore(startedAt) ? startedAt : at;
	}

	public boolean isActive() {
		return state == AttemptState.ACTIVE;
	}

	/** Active, but silent for too long: the last known state is old, the current one unknown. */
	public boolean isConnectionLost(Instant now) {
		return isActive() && leaseUntil.isBefore(now);
	}

	private void requireActive() {
		if (!isActive()) {
			throw new IllegalStateException("Attempt %d of step %d is already %s".formatted(id.getNo(), id.getSeq(), state));
		}
	}

	public AttemptId getId() {
		return id;
	}

	public int getSeq() {
		return id.getSeq();
	}

	public int getNo() {
		return id.getNo();
	}

	public String getMachine() {
		return machine;
	}

	public UUID getClaimKey() {
		return claimKey;
	}

	public AttemptState getState() {
		return state;
	}

	public Instant getStartedAt() {
		return startedAt;
	}

	public Instant getLeaseUntil() {
		return leaseUntil;
	}

	public Instant getEndedAt() {
		return endedAt;
	}

	public Integer getExitCode() {
		return exitCode;
	}

	public String getDetail() {
		return detail;
	}

}
