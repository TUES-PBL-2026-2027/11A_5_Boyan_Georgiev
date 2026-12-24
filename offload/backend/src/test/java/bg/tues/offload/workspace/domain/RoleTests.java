package bg.tues.offload.workspace.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RoleTests {

	@Test
	void ownerCanGrantEveryRole() {
		assertThat(Role.OWNER.canGrant(Role.OWNER)).isTrue();
		assertThat(Role.OWNER.canGrant(Role.ADMIN)).isTrue();
		assertThat(Role.OWNER.canGrant(Role.OPERATOR)).isTrue();
	}

	@Test
	void adminCanGrantOnlyOperator() {
		assertThat(Role.ADMIN.canGrant(Role.OWNER)).isFalse();
		assertThat(Role.ADMIN.canGrant(Role.ADMIN)).isFalse();
		assertThat(Role.ADMIN.canGrant(Role.OPERATOR)).isTrue();
	}

	@Test
	void operatorCannotGrantAnything() {
		for (Role role : Role.values()) {
			assertThat(Role.OPERATOR.canGrant(role)).isFalse();
		}
	}

	@Test
	void onlyOwnerAndAdminManageMachines() {
		assertThat(Role.OWNER.canManageMachines()).isTrue();
		assertThat(Role.ADMIN.canManageMachines()).isTrue();
		assertThat(Role.OPERATOR.canManageMachines()).isFalse();
	}

	@Test
	void onlyOwnerAndAdminCreateProjects() {
		assertThat(Role.OWNER.canManageProjects()).isTrue();
		assertThat(Role.ADMIN.canManageProjects()).isTrue();
		assertThat(Role.OPERATOR.canManageProjects()).isFalse();
	}

	@Test
	void onlyOwnerAndAdminOverseeEveryonesRuns() {
		assertThat(Role.OWNER.canOverseeAllRuns()).isTrue();
		assertThat(Role.ADMIN.canOverseeAllRuns()).isTrue();
		assertThat(Role.OPERATOR.canOverseeAllRuns()).isFalse();
	}

	@Test
	void mapsToTheLowercaseDatabaseValues() {
		for (Role role : Role.values()) {
			assertThat(Role.fromDbValue(role.dbValue())).isEqualTo(role);
		}
		assertThat(Role.ADMIN.dbValue()).isEqualTo("admin");
	}

}
