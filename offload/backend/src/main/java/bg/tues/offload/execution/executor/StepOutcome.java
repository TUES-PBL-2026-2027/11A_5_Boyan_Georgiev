package bg.tues.offload.execution.executor;

import bg.tues.offload.run.domain.AttemptState;

/** How an execution ended: SUCCEEDED, FAILED or CANCELLED, with an explanation for people. */
public record StepOutcome(AttemptState state, Integer exitCode, String detail) {

	public static StepOutcome failed(String detail) {
		return new StepOutcome(AttemptState.FAILED, null, detail);
	}

}
