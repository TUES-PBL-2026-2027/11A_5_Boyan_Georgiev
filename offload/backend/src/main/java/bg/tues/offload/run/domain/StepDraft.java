package bg.tues.offload.run.domain;

import java.util.Objects;
import java.util.Set;

/**
 * A step as requested by the client, before it is saved. {@code machine} may be null when the
 * client wants OffLoad to choose the machine (scheduling).
 */
public record StepDraft(int seq, StepKind kind, String machine, Set<Integer> requires, StepSpec spec) {

	public StepDraft {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(spec, "spec");
		machine = machine == null || machine.isBlank() ? null : machine.strip();
		requires = requires == null ? Set.of() : Set.copyOf(requires);
	}

	public StepDraft assignedTo(String chosenMachine) {
		return new StepDraft(seq, kind, chosenMachine, requires, spec);
	}

	public Step toStep(RunId run) {
		return new Step(new StepId(run, seq), machine, kind, spec, requires);
	}

	/**
	 * Does an already saved step answer this draft? Used for idempotent retries: a draft
	 * without a machine accepts whatever machine was chosen the first time.
	 */
	public boolean matches(Step step) {
		return seq == step.getSeq() && kind == step.getKind() && spec.equals(step.getSpec())
				&& requires.equals(step.getRequires()) && (machine == null || machine.equals(step.getMachine()));
	}

}
