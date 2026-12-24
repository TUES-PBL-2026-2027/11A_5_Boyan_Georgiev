package bg.tues.offload.run.service;

import bg.tues.offload.scheduling.domain.Placement;
import java.util.List;

/**
 * Result of {@code createRun}. {@code created} is false when the request was a retry; then
 * {@code placements} is empty, because the machines were chosen the first time.
 */
public record RunCreation(RunDetails details, boolean created, List<Placement> placements) {

	public RunCreation {
		placements = List.copyOf(placements);
	}

}
