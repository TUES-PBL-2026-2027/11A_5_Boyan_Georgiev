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

	/**
	 * Who may add a member with which role: the owner may grant any role (including a
	 * co-owner), an admin may only add operators and an operator may not add anyone.
	 */
	public boolean canGrant(Role newRole) {
		return switch (this) {
			case OWNER -> true;
			case ADMIN -> newRole == OPERATOR;
			case OPERATOR -> false;
		};
	}

	/** Registering, enabling and disabling machines is for owners and admins. */
	public boolean canManageMachines() {
		return this == OWNER || this == ADMIN;
	}

	/** Creating projects (and later setting project permissions) is for owners and admins. */
	public boolean canManageProjects() {
		return this == OWNER || this == ADMIN;
	}

	/**
	 * Owners and admins may approve and see every run in the workspace. An operator approves
	 * and sees only their own runs (engineering.md: rights and lifecycle).
	 */
	public boolean canOverseeAllRuns() {
		return this == OWNER || this == ADMIN;
	}

	public static Role fromDbValue(String value) {
		return Arrays.stream(values())
				.filter(role -> role.dbValue.equals(value))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unknown role: " + value));
	}

}
