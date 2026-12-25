package bg.tues.offload.run.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Composite primary key of {@code result}: the attempt plus the result's file name. */
@Embeddable
public class ResultId implements Serializable {

	@Column(name = "ws")
	private Long ws;

	@Column(name = "run_id")
	private UUID runId;

	@Column(name = "seq")
	private int seq;

	@Column(name = "no")
	private int no;

	@Column(name = "name")
	private String name;

	/** Required by JPA. */
	protected ResultId() {
	}

	public ResultId(AttemptId attempt, String name) {
		this.ws = attempt.getWs();
		this.runId = attempt.getRunId();
		this.seq = attempt.getSeq();
		this.no = attempt.getNo();
		this.name = Objects.requireNonNull(name, "name");
	}

	public AttemptId getAttempt() {
		return new AttemptId(new StepId(new RunId(ws, runId), seq), no);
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

	public String getName() {
		return name;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof ResultId that && seq == that.seq && no == that.no && Objects.equals(ws, that.ws)
				&& Objects.equals(runId, that.runId) && Objects.equals(name, that.name);
	}

	@Override
	public int hashCode() {
		return Objects.hash(ws, runId, seq, no, name);
	}

}
