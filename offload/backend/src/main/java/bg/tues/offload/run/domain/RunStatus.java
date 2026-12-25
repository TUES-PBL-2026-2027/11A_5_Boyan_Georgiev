package bg.tues.offload.run.domain;

/** Status of a whole run. It is always derived ({@link RunProgress}) and never stored, so it cannot be wrong. */
public enum RunStatus {

	/** Waiting for a human to approve it. Nothing runs yet. */
	PROPOSED,
	/** Approved; the next step waits for its machine. */
	QUEUED,
	/** At least one step is active on a machine. */
	RUNNING,
	/** Every step succeeded. */
	COMPLETED,
	/** A step failed and nothing else can continue without a retry. */
	FAILED,
	/** Cancellation was requested, but a machine has not confirmed that it stopped yet. */
	CANCELLING,
	/** Nothing runs any more because of a cancellation. */
	CANCELLED;

	public boolean isFinal() {
		return this == COMPLETED || this == CANCELLED;
	}

}
