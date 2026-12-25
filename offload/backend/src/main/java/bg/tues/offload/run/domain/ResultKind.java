package bg.tues.offload.run.domain;

import java.util.Arrays;

/** What a stored result is (column {@code result.kind}). */
public enum ResultKind {

	/** Any output file. */
	FILE("file"),
	/** Console output of the attempt. */
	LOG("log"),
	/** Structured measurements. */
	METRICS("metrics"),
	/** A proposed code change. */
	PATCH("patch"),
	/** Saved program state. */
	CHECKPOINT("checkpoint"),
	/** A text conclusion. */
	SUMMARY("summary");

	private final String dbValue;

	ResultKind(String dbValue) {
		this.dbValue = dbValue;
	}

	public String dbValue() {
		return dbValue;
	}

	public static ResultKind fromDbValue(String value) {
		return Arrays.stream(values()).filter(item -> item.dbValue.equals(value)).findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unknown ResultKind: " + value));
	}

}
