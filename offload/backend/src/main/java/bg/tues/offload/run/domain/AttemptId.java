package bg.tues.offload.run.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Composite primary key of {@code attempt}: the step plus the attempt number, starting at 1. */
@Embeddable
public class AttemptId implements Serializable {

	@Column(name = "ws")
	private Long ws;

	@Column(name = "run_id")
	private UUID runId;

	@Column(name = "seq")
	private int seq;

	@Column(name = "no")
	private int no;

	/** Required by JPA. */
	protected AttemptId() {
	}

	public AttemptId(StepId step, int no) {
		if (no <= 0) {
			throw new IllegalArgumentException("Attempt numbers start at 1");
		}
		this.ws = step.getWs();
		this.runId = step.getRunId();
		this.seq = step.getSeq();
		this.no = no;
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

	public int getNo() {
		return no;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof AttemptId that && seq == that.seq && no == that.no && Objects.equals(ws, that.ws)
				&& Objects.equals(runId, that.runId);
	}

	@Override
	public int hashCode() {
		return Objects.hash(ws, runId, seq, no);
	}

}
