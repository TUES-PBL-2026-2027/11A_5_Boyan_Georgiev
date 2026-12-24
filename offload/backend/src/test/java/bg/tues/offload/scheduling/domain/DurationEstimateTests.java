package bg.tues.offload.scheduling.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class DurationEstimateTests {

	@Test
	void medianIgnoresOneOutlier() {
		List<Duration> samples = List.of(Duration.ofSeconds(60), Duration.ofSeconds(3600), Duration.ofSeconds(70));

		assertThat(DurationEstimate.median(samples)).isEqualTo(Duration.ofSeconds(70));
		assertThat(DurationEstimate.median(List.of(Duration.ofSeconds(10), Duration.ofSeconds(20))))
				.isEqualTo(Duration.ofSeconds(15));
	}

	@Test
	void threeSamplesAreNeededForConfidence() {
		assertThat(DurationEstimate.isConfident(List.of(Duration.ZERO, Duration.ZERO))).isFalse();
		assertThat(DurationEstimate.isConfident(List.of(Duration.ZERO, Duration.ZERO, Duration.ZERO))).isTrue();
		assertThat(DurationEstimate.format(Duration.ofSeconds(250))).isEqualTo("4 min 10 s");
	}

}
