package bg.tues.offload.run.domain;

import java.util.Arrays;

/**
 * How a step is executed (column {@code step.kind}). Each kind gets its own
 * {@code StepExecutor} implementation in the execution module.
 */
public enum StepKind {

	/** An operating-system process: tests, a build, training script. */
	PROCESS("process"),
	/** An AI agent with a concrete goal, allowed tools and a budget. */
	AGENT("agent");

	private final String dbValue;

	StepKind(String dbValue) {
		this.dbValue = dbValue;
	}

	public String dbValue() {
		return dbValue;
	}

	public static StepKind fromDbValue(String value) {
		return Arrays.stream(values()).filter(kind -> kind.dbValue.equals(value)).findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unknown step kind: " + value));
	}

}
