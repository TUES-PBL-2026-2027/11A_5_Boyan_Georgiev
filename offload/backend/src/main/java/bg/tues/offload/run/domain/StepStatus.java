package bg.tues.offload.run.domain;

/** Status of one step, derived from the run, its attempts and its prerequisites. */
public enum StepStatus {

	/** The run is not approved yet. */
	PROPOSED,
	/** Waits for earlier steps to succeed. */
	WAITING,
	/** Ready; waits for its machine. */
	QUEUED,
	/** The machine is working on it. */
	RUNNING,
	/** The machine has been silent for longer than its lease. The work may still be going on. */
	CONNECTION_LOST,
	SUCCEEDED,
	FAILED,
	/** A step it depends on failed, so it cannot start. */
	BLOCKED,
	CANCELLED

}
