package bg.tues.offload.workspace.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import bg.tues.offload.TestcontainersConfiguration;
import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.domain.MemberId;
import bg.tues.offload.workspace.domain.Role;
import bg.tues.offload.workspace.domain.Workspace;
import bg.tues.offload.workspace.domain.WorkspaceKind;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** Maps workspace and member entities against the real Flyway schema in PostgreSQL. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class WorkspaceRepositoryTests {

	@Autowired
	private WorkspaceRepository workspaces;

	@Autowired
	private MemberRepository members;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void savesWorkspaceWithGeneratedIdAndLowercaseKind() {
		Workspace saved = workspaces.saveAndFlush(new Workspace("  TUES team ", WorkspaceKind.ENTERPRISE));

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getName()).isEqualTo("TUES team");
		assertThat(jdbc.queryForObject("SELECT kind FROM workspace WHERE id = ?", String.class, saved.getId()))
				.isEqualTo("enterprise");
	}

	@Test
	void savesMembersUnderCompositeKeyAndListsThemByWorkspace() {
		Workspace team = workspaces.save(new Workspace("TUES team", WorkspaceKind.ENTERPRISE));
		Workspace other = workspaces.save(new Workspace("Boyan", WorkspaceKind.PERSONAL));
		members.save(new Member(new MemberId(team.getId(), "maria"), Role.OPERATOR));
		members.save(new Member(new MemberId(team.getId(), "boyan"), Role.OWNER));
		members.save(new Member(new MemberId(other.getId(), "boyan"), Role.OWNER));
		members.flush();

		assertThat(members.findByIdWsOrderByIdActorAsc(team.getId()))
				.extracting(Member::getActor, Member::getRole)
				.containsExactly(
						tuple("boyan", Role.OWNER),
						tuple("maria", Role.OPERATOR));
		assertThat(members.findById(new MemberId(other.getId(), "boyan"))).isPresent();
		assertThat(jdbc.queryForObject("SELECT role FROM member WHERE ws = ? AND actor = 'maria'",
				String.class, team.getId())).isEqualTo("operator");
	}

}
