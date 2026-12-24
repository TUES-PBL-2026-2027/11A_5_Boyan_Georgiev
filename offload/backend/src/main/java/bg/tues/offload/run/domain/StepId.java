package bg.tues.offload.run.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Composite primary key of {@code step}: (workspace, run, sequence number). */
@Embeddable
public class StepId implements Serializable {

	@Column(name = "ws")
	private Long ws;

	@Column(name = "run_id")
	private UUID runId;

	@Column(name = "seq")
	private int seq;

	/** Required by JPA. */
	protected StepId() {
	}

	public StepId(RunId run, int seq) {
		Objects.requireNonNull(run, "run");
		if (seq <= 0) {
			throw new IllegalArgumentException("Step numbers start at 1");
		}
		this.ws = run.getWs();
		this.runId = run.getId();
		this.seq = seq;
	}

	public Long getWs() {
		return ws;
	}

	public UUID getRunId() {
		return runId;
	}

	public int getSeq() {
		return seq;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof StepId that && seq == that.seq && Objects.equals(ws, that.ws)
				&& Objects.equals(runId, that.runId);
	}

	@Override
	public int hashCode() {
		return Objects.hash(ws, runId, seq);
	}

}
