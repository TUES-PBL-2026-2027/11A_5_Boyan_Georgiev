package bg.tues.offload.run.domain;

import bg.tues.offload.machine.domain.ResourceRequirements;
import java.util.List;
import java.util.Objects;

/**
 * What a step does and needs, stored as the {@code step.spec} jsonb object. Mirrors the
 * fields of docs/example-plan.json: profile, inputs, resources, timeout and outputs.
 *
 * @param profile        a named, allowed configuration such as "vision-eval-v1"
 * @param command        program and arguments for a process step; empty for an agent step
 * @param resources      what the step needs from a single machine
 * @param timeoutSeconds hard limit for one attempt
 * @param inputs         e.g. "snapshot:src", "result:1/metrics.json"
 * @param outputs        names of the files the step must produce
 */
public record StepSpec(String profile, List<String> command, ResourceRequirements resources, int timeoutSeconds,
		List<String> inputs, List<String> outputs) {

	public StepSpec {
		if (profile == null || profile.isBlank()) {
			throw new IllegalArgumentException("Step profile must not be blank");
		}
		profile = profile.strip();
		if (timeoutSeconds <= 0) {
			throw new IllegalArgumentException("Step timeout must be positive");
		}
		command = command == null ? List.of() : List.copyOf(command);
		resources = Objects.requireNonNullElse(resources, ResourceRequirements.none());
		inputs = inputs == null ? List.of() : List.copyOf(inputs);
		outputs = outputs == null ? List.of() : List.copyOf(outputs);
	}

}
