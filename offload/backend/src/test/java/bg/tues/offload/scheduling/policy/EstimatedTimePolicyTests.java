package bg.tues.offload.scheduling.policy;

import static bg.tues.offload.scheduling.policy.PolicyTestData.WS;
import static bg.tues.offload.scheduling.policy.PolicyTestData.context;
import static bg.tues.offload.scheduling.policy.PolicyTestData.machine;
import static bg.tues.offload.scheduling.policy.PolicyTestData.step;
import static org.assertj.core.api.Assertions.assertThat;

import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.scheduling.domain.DurationHistory;
import bg.tues.offload.scheduling.domain.Placement;
import bg.tues.offload.scheduling.domain.SchedulingContext;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EstimatedTimePolicyTests {

	/** In-memory history: machine → durations of profile "eval-v1". */
	private final Map<String, List<Duration>> runs = new HashMap<>();

	private final DurationHistory history = (ws, machine, profile, limit) ->
			ws.equals(WS) && profile.equals("eval-v1") ? runs.getOrDefault(machine, List.of()) : List.of();

	private final EstimatedTimePolicy policy = new EstimatedTimePolicy(history);

	private final List<Machine> machines = List.of(machine("desktop", 8, 32768, 0), machine("laptop", 4, 8192, 0));

	@Test
	void choosesTheMachineWithTheSmallestMedian() {
		runs.put("desktop", minutes(9, 10, 30));
		runs.put("laptop", minutes(6, 7, 8));

		Placement placement = policy.selectMachine(step(1, null, 2, 1024, 0), machines, context());

		assertThat(placement.machine()).isEqualTo("laptop");
		assertThat(placement.estimate()).isEqualTo(Duration.ofMinutes(7));
		assertThat(placement.reason()).isEqualTo(
				"expected to finish first: 7 min 0 s (median of 3 runs of 'eval-v1') after 0 s already planned there");
	}

	@Test
	void workAlreadyPlannedOnAMachineCountsAsWaiting() {
		runs.put("desktop", minutes(9, 10, 11));
		runs.put("laptop", minutes(6, 7, 8));
		SchedulingContext context = context();
		context.recordPlacement("laptop", Duration.ofMinutes(7));

		assertThat(policy.selectMachine(step(2, null, 2, 1024, 0), machines, context).machine()).isEqualTo("desktop");
	}

	@Test
	void machinesWithRealDataGoBeforeGuesses() {
		runs.put("laptop", minutes(20, 21, 22));
		runs.put("desktop", minutes(1, 1));

		assertThat(policy.selectMachine(step(1, null, 2, 1024, 0), machines, context()).machine()).isEqualTo("laptop");
	}

	@Test
	void withoutEnoughHistoryFallsBackToTheFreestMachineWithLowConfidence() {
		runs.put("laptop", minutes(1));

		Placement placement = policy.selectMachine(step(1, null, 2, 1024, 0), machines, context());

		assertThat(placement.machine()).isEqualTo("desktop");
		assertThat(placement.estimate()).isNull();
		assertThat(placement.reason()).startsWith("low confidence");
	}

	@Test
	void neverChoosesAMachineThatCannotTakeTheStep() {
		runs.put("laptop", minutes(1, 1, 1));

		assertThat(policy.selectMachine(step(1, null, 6, 1024, 0), machines, context()).machine()).isEqualTo("desktop");
	}

	private static List<Duration> minutes(long... values) {
		return java.util.Arrays.stream(values).mapToObj(Duration::ofMinutes).toList();
	}

}
