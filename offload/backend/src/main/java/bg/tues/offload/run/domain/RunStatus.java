package bg.tues.offload.run.domain;

/**
 * Plan states from engineering.md (algorithm, step 6). The status is derived, not stored:
 * approval comes from the run row; the execution states will come from the attempts.
 */
public enum RunStatus {

	/** Created and waiting for a human to approve it. Nothing runs yet. */
	PROPOSED,
	/** Approved; steps may now be dispatched to their machines. */
	APPROVED

}
