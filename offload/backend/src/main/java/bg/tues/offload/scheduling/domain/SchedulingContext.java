package bg.tues.offload.scheduling.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * What a policy needs to know besides the step and the machines: the current time, when a
 * machine counts as offline, and what was already placed on each machine in the same plan.
 * In the pilot a machine runs one step at a time, so earlier placements mean waiting.
 */
public final class SchedulingContext {

	private final Long ws;
	private final Instant now;
	private final Duration staleAfter;
	private final Map<String, Integer> placedSteps = new HashMap<>();
	private final Map<String, Duration> plannedWork = new HashMap<>();

	public SchedulingContext(Long ws, Instant now, Duration staleAfter) {
		this.ws = Objects.requireNonNull(ws, "ws");
		this.now = Objects.requireNonNull(now, "now");
		this.staleAfter = Objects.requireNonNull(staleAfter, "staleAfter");
	}

	/** Remembers a placement so the next steps of the plan see the machine as busier. */
	public void recordPlacement(String machine, Duration expectedWork) {
		placedSteps.merge(machine, 1, Integer::sum);
		plannedWork.merge(machine, expectedWork, Duration::plus);
	}

	public int placedSteps(String machine) {
		return placedSteps.getOrDefault(machine, 0);
	}

	public Duration plannedWork(String machine) {
		return plannedWork.getOrDefault(machine, Duration.ZERO);
	}

	public Long ws() {
		return ws;
	}

	public Instant now() {
		return now;
	}

	public Duration staleAfter() {
		return staleAfter;
	}

}
