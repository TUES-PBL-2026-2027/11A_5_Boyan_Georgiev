package bg.tues.offload.run.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Derives the status of a run and of each step from the facts in the database: approval,
 * cancel request and attempts. Nothing here is stored, so a status can never disagree with
 * the attempts (engineering.md, algorithm step 6).
 */
public final class RunProgress {

	private final RunStatus status;
	private final Map<Integer, StepStatus> steps;

	private RunProgress(RunStatus status, Map<Integer, StepStatus> steps) {
		this.status = status;
		this.steps = steps;
	}

	public static RunProgress of(Run run, List<Step> steps, Collection<Attempt> attempts, Instant now) {
		Map<Integer, Attempt> latest = new HashMap<>();
		for (Attempt attempt : attempts) {
			latest.merge(attempt.getSeq(), attempt, (a, b) -> a.getNo() > b.getNo() ? a : b);
		}
		Map<Integer, StepStatus> bySeq = new TreeMap<>();
		// Steps only depend on smaller numbers, so in this order every prerequisite is already known.
		steps.stream().sorted(Comparator.comparingInt(Step::getSeq))
				.forEach(step -> bySeq.put(step.getSeq(), statusOf(run, step, latest.get(step.getSeq()), bySeq, now)));
		return new RunProgress(statusOf(run, bySeq.values()), bySeq);
	}

	private static StepStatus statusOf(Run run, Step step, Attempt last, Map<Integer, StepStatus> earlier, Instant now) {
		if (last != null) {
			if (last.isActive()) {
				return last.isConnectionLost(now) ? StepStatus.CONNECTION_LOST : StepStatus.RUNNING;
			}
			if (last.getState() == AttemptState.SUCCEEDED) {
				return StepStatus.SUCCEEDED;
			}
			if (last.getState() == AttemptState.CANCELLED) {
				return StepStatus.CANCELLED;
			}
			if (last.getNo() >= step.getAttemptsAllowed()) {
				return StepStatus.FAILED;
			}
		}
		if (run.isCancelRequested()) {
			return StepStatus.CANCELLED;
		}
		if (!run.isApproved()) {
			return StepStatus.PROPOSED;
		}
		List<StepStatus> required = step.getRequires().stream().map(earlier::get).toList();
		if (required.contains(StepStatus.FAILED) || required.contains(StepStatus.BLOCKED)) {
			return StepStatus.BLOCKED;
		}
		return required.stream().allMatch(StepStatus.SUCCEEDED::equals) ? StepStatus.QUEUED : StepStatus.WAITING;
	}

	private static RunStatus statusOf(Run run, Collection<StepStatus> steps) {
		boolean active = steps.contains(StepStatus.RUNNING) || steps.contains(StepStatus.CONNECTION_LOST);
		if (!steps.isEmpty() && steps.stream().allMatch(StepStatus.SUCCEEDED::equals)) {
			return RunStatus.COMPLETED; // also after a late cancel: a real result is never thrown away
		}
		if (run.isCancelRequested()) {
			return active ? RunStatus.CANCELLING : RunStatus.CANCELLED;
		}
		if (!run.isApproved()) {
			return RunStatus.PROPOSED;
		}
		if (active) {
			return RunStatus.RUNNING;
		}
		return steps.contains(StepStatus.QUEUED) ? RunStatus.QUEUED : RunStatus.FAILED;
	}

	public RunStatus status() {
		return status;
	}

	public StepStatus stepStatus(int seq) {
		return steps.get(seq);
	}

}
