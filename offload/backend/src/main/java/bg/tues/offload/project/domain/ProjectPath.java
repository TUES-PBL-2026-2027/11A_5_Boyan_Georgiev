package bg.tues.offload.project.domain;

/**
 * File paths inside a snapshot. engineering.md (algorithm, step 1) requires normalized
 * relative paths that never leave the project root, so a malicious or buggy client cannot
 * make a machine read or write "../../.ssh/id_rsa". Paths are rejected, not repaired, so
 * every machine sees exactly the same names.
 */
public final class ProjectPath {

	static final int MAX_LENGTH = 1024;

	private ProjectPath() {
	}

	public static String requireRelative(String path) {
		if (path == null || path.isEmpty() || path.length() > MAX_LENGTH) {
			throw invalid(path, "must have 1 to " + MAX_LENGTH + " characters");
		}
		if (path.indexOf('\\') >= 0 || path.indexOf('\0') >= 0) {
			throw invalid(path, "must use '/' as separator and no control characters");
		}
		if (path.startsWith("/")) {
			throw invalid(path, "must be relative to the project root");
		}
		for (String segment : path.split("/", -1)) {
			if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
				throw invalid(path, "must not contain empty, '.' or '..' segments");
			}
		}
		return path;
	}

	private static IllegalArgumentException invalid(String path, String reason) {
		return new IllegalArgumentException("Invalid path '%s': %s".formatted(path, reason));
	}

}
