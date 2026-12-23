package bg.tues.offload.workspace.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class WorkspaceKindTests {

	@Test
	void onlyEnterpriseWorkspacesAllowMoreMembers() {
		assertThat(WorkspaceKind.ENTERPRISE.allowsMoreMembers()).isTrue();
		assertThat(WorkspaceKind.PERSONAL.allowsMoreMembers()).isFalse();
	}

}
