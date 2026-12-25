package bg.tues.offload.run.service;

import bg.tues.offload.run.domain.Attempt;
import bg.tues.offload.run.domain.Result;
import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.RunProgress;
import bg.tues.offload.run.domain.Step;
import java.util.List;
import java.util.Map;

/**
 * A run with everything known about it: steps in order, all attempts, results and the derived
 * status.
 *
 * @param stepsAhead       for each queued step, how many steps its machine will do first
 * @param safeToDisconnect the requester's computer is no longer needed: the plan is approved
 *                         and every input file is stored on the coordinator
 */
public record RunDetails(Run run, List<Step> steps, List<Attempt> attempts, List<Result> results,
		RunProgress progress, Map<Integer, Integer> stepsAhead, boolean safeToDisconnect) {

	public RunDetails {
		steps = List.copyOf(steps);
		attempts = List.copyOf(attempts);
		results = List.copyOf(results);
		stepsAhead = Map.copyOf(stepsAhead);
	}

}
