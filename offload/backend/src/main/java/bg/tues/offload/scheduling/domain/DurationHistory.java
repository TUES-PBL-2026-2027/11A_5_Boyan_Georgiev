package bg.tues.offload.scheduling.domain;

import java.time.Duration;
import java.util.List;

/**
 * How long earlier successful attempts of a profile took on a machine (decision 17: every
 * measurement improves later estimates). An interface, so policies are tested without a database.
 */
public interface DurationHistory {

	/** Most recent first, at most {@code limit} entries. */
	List<Duration> successfulDurations(Long ws, String machine, String profile, int limit);

}
