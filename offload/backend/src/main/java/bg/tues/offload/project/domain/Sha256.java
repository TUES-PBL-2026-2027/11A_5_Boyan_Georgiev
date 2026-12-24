package bg.tues.offload.project.domain;

import java.util.regex.Pattern;

/**
 * Content hashes. Files are addressed by the SHA-256 of their bytes, so the same content is
 * stored and transferred once, and a changed file always gets a new name.
 */
public final class Sha256 {

	/** Same rule as the CHECK constraint on {@code object_ref.sha}: 64 lowercase hex digits. */
	private static final Pattern HEX = Pattern.compile("[0-9a-f]{64}");

	private Sha256() {
	}

	public static String require(String sha) {
		if (sha == null || !HEX.matcher(sha).matches()) {
			throw new IllegalArgumentException("Not a SHA-256 hash (64 lowercase hex digits): " + sha);
		}
		return sha;
	}

}
