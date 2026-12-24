package bg.tues.offload.run.service;

import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.Step;
import java.util.List;

/** A run with its steps in order. */
public record RunDetails(Run run, List<Step> steps) {

	public RunDetails {
		steps = List.copyOf(steps);
	}

}
