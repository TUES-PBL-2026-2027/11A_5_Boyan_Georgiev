package bg.tues.offload.scheduling.domain;

import java.time.Duration;
import java.util.Objects;

/**
 * The decision for one step: which machine and why, or why no machine fits. The reason is
 * meant for the human who approves the plan ("show the distribution before start").
 *
 * @param machine  the chosen machine, or {@code null} if none can take the step
 * @param estimate expected duration if the policy could estimate it, otherwise {@code null}
 */
public record Placement(int seq, String machine, PolicyType policy, String reason, Duration estimate) {

	public Placement {
		Objects.requireNonNull(policy, "policy");
		Objects.requireNonNull(reason, "reason");
	}

	public static Placement chosen(int seq, String machine, PolicyType policy, String reason, Duration estimate) {
		return new Placement(seq, Objects.requireNonNull(machine, "machine"), policy, reason, estimate);
	}

	public static Placement impossible(int seq, PolicyType policy, String reason) {
		return new Placement(seq, null, policy, reason, null);
	}

	public boolean isPossible() {
		return machine != null;
	}

}
