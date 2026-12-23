package bg.tues.offload.workspace.domain;

import java.util.Arrays;

/** Whether a workspace belongs to one person or to a team (column {@code workspace.kind}). */
public enum WorkspaceKind {

	PERSONAL("personal"),
	ENTERPRISE("enterprise");

	private final String dbValue;

	WorkspaceKind(String dbValue) {
		this.dbValue = dbValue;
	}

	/** The lowercase value stored in the database, as required by the CHECK constraint. */
	public String dbValue() {
		return dbValue;
	}

	/** Decision 35: a personal workspace has exactly one member, its owner. */
	public boolean allowsMoreMembers() {
		return this == ENTERPRISE;
	}

	public static WorkspaceKind fromDbValue(String value) {
		return Arrays.stream(values())
				.filter(kind -> kind.dbValue.equals(value))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unknown workspace kind: " + value));
	}

}
