package bg.tues.offload.run.domain;

import java.util.Arrays;

/** Stored state of one attempt (column {@code attempt.state}). Only ACTIVE can still change. */
public enum AttemptState {

	/** Holds the machine's slot. The machine may be working or unreachable. */
	ACTIVE("active"),
	/** Finished and its outputs were accepted. */
	SUCCEEDED("succeeded"),
	/** The machine confirmed an error. */
	FAILED("failed"),
	/** A person confirmed that the lost process no longer runs. */
	EXPIRED("expired"),
	/** The machine confirmed that it stopped the work. */
	CANCELLED("cancelled");

	private final String dbValue;

	AttemptState(String dbValue) {
		this.dbValue = dbValue;
	}

	public String dbValue() {
		return dbValue;
	}

	public static AttemptState fromDbValue(String value) {
		return Arrays.stream(values()).filter(item -> item.dbValue.equals(value)).findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unknown AttemptState: " + value));
	}

}
