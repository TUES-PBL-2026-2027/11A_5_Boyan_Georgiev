package bg.tues.offload.execution.service;

import bg.tues.offload.run.domain.AttemptState;
import bg.tues.offload.run.domain.ResultKind;
import java.util.List;

/** The final report of a machine about one attempt. */
public record Completion(AttemptState state, Integer exitCode, String detail, List<Output> outputs) {

	public Completion {
		if (state != AttemptState.SUCCEEDED && state != AttemptState.FAILED && state != AttemptState.CANCELLED) {
			throw new IllegalArgumentException("A machine reports SUCCEEDED, FAILED or CANCELLED, not " + state);
		}
		outputs = outputs == null ? List.of() : List.copyOf(outputs);
	}

	public record Output(String name, ResultKind kind, String sha) {
	}

}
