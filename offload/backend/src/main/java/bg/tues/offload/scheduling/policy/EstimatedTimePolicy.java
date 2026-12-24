package bg.tues.offload.scheduling.policy;

import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.scheduling.domain.DurationEstimate;
import bg.tues.offload.scheduling.domain.DurationHistory;
import bg.tues.offload.scheduling.domain.Placement;
import bg.tues.offload.scheduling.domain.PolicyType;
import bg.tues.offload.scheduling.domain.SchedulingContext;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Chooses the machine expected to finish first: work already planned on it in this plan
 * plus the median duration of the same profile there (engineering.md, algorithm step 4).
 * A machine with fewer than three earlier runs has a low-confidence estimate; machines with
 * real data go first, and if no machine has data the choice falls back to "free slot, then
 * stable machine name", like {@link ResourceBasedPolicy}. Transfer time is not counted yet,
 * because the schema has no object locations.
 */
@Component
public class EstimatedTimePolicy extends AutomaticPolicy {

	/** How many recent runs are looked at; older ones may describe old hardware or code. */
	static final int HISTORY_LIMIT = 20;

	private final DurationHistory history;

	public EstimatedTimePolicy(DurationHistory history) {
		this.history = history;
	}

	@Override
	public PolicyType type() {
		return PolicyType.ESTIMATED_TIME;
	}

	@Override
	protected Placement choose(StepDraft step, List<Machine> candidates, SchedulingContext context) {
		String profile = step.spec().profile();
		Optional<Estimated> fastest = candidates.stream()
				.map(machine -> estimate(machine, profile, context))
				.flatMap(Optional::stream)
				.min(Comparator.comparing(Estimated::finish).thenComparing(e -> e.machine().getName()));
		if (fastest.isPresent()) {
			Estimated best = fastest.get();
			String reason = "expected to finish first: %s (median of %d runs of '%s') after %s already planned there"
					.formatted(DurationEstimate.format(best.median()), best.samples(), profile,
							DurationEstimate.format(context.plannedWork(best.machine().getName())));
			return Placement.chosen(step.seq(), best.machine().getName(), type(), reason, best.median());
		}
		Machine fallback = candidates.stream().min(ResourceBasedPolicy.order(context)).orElseThrow();
		String reason = "low confidence: fewer than %d earlier runs of '%s' on any machine; chose the freest machine"
				.formatted(DurationEstimate.MIN_SAMPLES, profile);
		return Placement.chosen(step.seq(), fallback.getName(), type(), reason, null);
	}

	private Optional<Estimated> estimate(Machine machine, String profile, SchedulingContext context) {
		List<Duration> samples = history.successfulDurations(context.ws(), machine.getName(), profile, HISTORY_LIMIT);
		if (!DurationEstimate.isConfident(samples)) {
			return Optional.empty();
		}
		Duration median = DurationEstimate.median(samples);
		return Optional.of(new Estimated(machine, median, samples.size(),
				context.plannedWork(machine.getName()).plus(median)));
	}

	private record Estimated(Machine machine, Duration median, int samples, Duration finish) {
	}

}
