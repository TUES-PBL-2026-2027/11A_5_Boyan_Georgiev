package bg.tues.offload.run.domain;

import java.util.Arrays;

/** What the user gets back from a run (column {@code run.result_mode}). */
public enum ResultMode {

	/** Files such as metrics or logs; the user's code is not touched. */
	ARTIFACTS("artifacts"),
	/** A patch that the user reviews and applies themselves. */
	PATCH("patch"),
	/** The patch is applied to the working copy automatically after success. */
	APPLY("apply");

	private final String dbValue;

	ResultMode(String dbValue) {
		this.dbValue = dbValue;
	}

	public String dbValue() {
		return dbValue;
	}

	public static ResultMode fromDbValue(String value) {
		return Arrays.stream(values()).filter(mode -> mode.dbValue.equals(value)).findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unknown result mode: " + value));
	}

}
