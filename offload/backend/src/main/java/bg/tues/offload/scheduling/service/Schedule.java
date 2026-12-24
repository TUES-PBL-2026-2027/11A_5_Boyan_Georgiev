package bg.tues.offload.scheduling.service;

import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.scheduling.domain.Placement;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The placements of all steps of one plan. */
public record Schedule(List<Placement> placements) {

	public Schedule {
		placements = List.copyOf(placements);
	}

	public boolean isComplete() {
		return placements.stream().allMatch(Placement::isPossible);
	}

	/** "step 2: no machine can take it (...)" for every step without a machine. */
	public List<String> problems() {
		return placements.stream()
				.filter(placement -> !placement.isPossible())
				.map(placement -> "step %d: %s".formatted(placement.seq(), placement.reason()))
				.toList();
	}

	/** The drafts with the chosen machines filled in. Only valid for a complete schedule. */
	public List<StepDraft> assign(List<StepDraft> drafts) {
		if (!isComplete()) {
			throw new IllegalStateException("Cannot assign an incomplete schedule");
		}
		Map<Integer, Placement> bySeq = placements.stream()
				.collect(Collectors.toMap(Placement::seq, Function.identity()));
		return drafts.stream().map(draft -> draft.assignedTo(bySeq.get(draft.seq()).machine())).toList();
	}

}
