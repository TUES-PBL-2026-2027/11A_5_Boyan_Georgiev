package bg.tues.offload.scheduling.domain;

import java.time.Duration;
import java.util.List;

/**
 * The median of earlier durations. The median ignores a single unusually slow or fast run,
 * which an average would not (engineering.md, algorithm step 4: "median time for the same profile").
 */
public final class DurationEstimate {

	/** Below this many samples the estimate is marked as low confidence. */
	public static final int MIN_SAMPLES = 3;

	private DurationEstimate() {
	}

	public static Duration median(List<Duration> samples) {
		if (samples.isEmpty()) {
			throw new IllegalArgumentException("No samples");
		}
		List<Duration> sorted = samples.stream().sorted().toList();
		int middle = sorted.size() / 2;
		if (sorted.size() % 2 == 1) {
			return sorted.get(middle);
		}
		return sorted.get(middle - 1).plus(sorted.get(middle)).dividedBy(2);
	}

	public static boolean isConfident(List<Duration> samples) {
		return samples.size() >= MIN_SAMPLES;
	}

	/** "4 min 10 s", for reasons shown to people. */
	public static String format(Duration duration) {
		long seconds = duration.toSeconds();
		if (seconds < 60) {
			return seconds + " s";
		}
		return "%d min %d s".formatted(seconds / 60, seconds % 60);
	}

}
