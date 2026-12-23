package bg.tues.offload.workspace.domain;

import java.util.Arrays;

/**
 * A member's role inside one workspace (column {@code member.role}).
 * Declared from the most to the least powerful role.
 */
public enum Role {

	/** Manages the workspace and its admins. */
	OWNER("owner"),
	/** Connects and removes machines, manages operators and project permissions. */
	ADMIN("admin"),
	/** Proposes and approves their own work on permitted projects. */
	OPERATOR("operator");

	private final String dbValue;

	Role(String dbValue) {
		this.dbValue = dbValue;
	}

	/** The lowercase value stored in the database, as required by the CHECK constraint. */
	public String dbValue() {
		return dbValue;
	}

	public static Role fromDbValue(String value) {
		return Arrays.stream(values())
				.filter(role -> role.dbValue.equals(value))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unknown role: " + value));
	}

}
