package bg.tues.offload.common.web;

/** Validation rules for user-chosen identifiers that appear in URLs. */
public final class Identifiers {

	/** Machine names, project ids, snapshot ids: safe in a URL path without escaping. */
	public static final String NAME_PATTERN = "[A-Za-z0-9._-]{1,64}";

	/** SHA-256 in lowercase hex, as stored in {@code object_ref.sha}. */
	public static final String SHA256_PATTERN = "[0-9a-f]{64}";

	private Identifiers() {
	}

}
