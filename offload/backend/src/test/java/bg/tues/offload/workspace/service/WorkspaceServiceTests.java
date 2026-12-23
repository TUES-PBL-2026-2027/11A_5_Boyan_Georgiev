package bg.tues.offload.workspace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bg.tues.offload.common.error.ConflictException;
import bg.tues.offload.common.error.ForbiddenException;
import bg.tues.offload.common.error.NotFoundException;
import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.domain.MemberId;
import bg.tues.offload.workspace.domain.Role;
import bg.tues.offload.workspace.domain.Workspace;
import bg.tues.offload.workspace.domain.WorkspaceKind;
import bg.tues.offload.workspace.repository.MemberRepository;
import bg.tues.offload.workspace.repository.WorkspaceRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/** Business rules of WorkspaceService with mocked repositories (no database). */
@ExtendWith(MockitoExtension.class)
class WorkspaceServiceTests {

	private static final Long WS = 7L;

	@Mock
	private WorkspaceRepository workspaces;

	@Mock
	private MemberRepository members;

	@InjectMocks
	private WorkspaceService service;

	@Test
	void creatorBecomesOwnerOfTheNewWorkspace() {
		when(workspaces.save(any())).thenAnswer(call -> withId(call.getArgument(0), WS));

		Workspace created = service.create("TUES team", WorkspaceKind.ENTERPRISE, "boyan");

		ArgumentCaptor<Member> owner = ArgumentCaptor.forClass(Member.class);
		verify(members).save(owner.capture());
		assertThat(created.getId()).isEqualTo(WS);
		assertThat(owner.getValue().getId()).isEqualTo(new MemberId(WS, "boyan"));
		assertThat(owner.getValue().getRole()).isEqualTo(Role.OWNER);
	}

	@Test
	void adminAddsOperator() {
		givenMember("ivan", Role.ADMIN);
		when(members.save(any())).thenAnswer(call -> call.getArgument(0));

		Member added = service.addMember(WS, "ivan", "maria", Role.OPERATOR);

		assertThat(added.getActor()).isEqualTo("maria");
		assertThat(added.getRole()).isEqualTo(Role.OPERATOR);
	}

	@Test
	void adminCannotAddAnotherAdmin() {
		givenMember("ivan", Role.ADMIN);

		assertThatThrownBy(() -> service.addMember(WS, "ivan", "petar", Role.ADMIN))
				.isInstanceOf(ForbiddenException.class);
		verify(members, never()).save(any());
	}

	@Test
	void operatorCannotAddMembers() {
		givenMember("maria", Role.OPERATOR);

		assertThatThrownBy(() -> service.addMember(WS, "maria", "petar", Role.OPERATOR))
				.isInstanceOf(ForbiddenException.class);
	}

	@Test
	void outsiderSeesTheWorkspaceAsMissing() {
		when(members.findById(new MemberId(WS, "stranger"))).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.listMembers(WS, "stranger"))
				.isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> service.addMember(WS, "stranger", "x", Role.OPERATOR))
				.isInstanceOf(NotFoundException.class);
	}

	@Test
	void addingAnExistingMemberIsAConflict() {
		givenMember("boyan", Role.OWNER);
		when(members.existsById(new MemberId(WS, "maria"))).thenReturn(true);

		assertThatThrownBy(() -> service.addMember(WS, "boyan", "maria", Role.ADMIN))
				.isInstanceOf(ConflictException.class);
		verify(members, never()).save(any());
	}

	@Test
	void personalWorkspaceCannotGetMoreMembers() {
		givenMember(WorkspaceKind.PERSONAL, "boyan", Role.OWNER);

		assertThatThrownBy(() -> service.addMember(WS, "boyan", "maria", Role.OPERATOR))
				.isInstanceOf(ConflictException.class)
				.hasMessage("A personal workspace has exactly one member");
		verify(members, never()).save(any());
	}

	private void givenMember(String actor, Role role) {
		givenMember(WorkspaceKind.ENTERPRISE, actor, role);
	}

	/** A workspace of the given kind in which {@code actor} has {@code role}. */
	private void givenMember(WorkspaceKind kind, String actor, Role role) {
		MemberId id = new MemberId(WS, actor);
		when(members.findById(id)).thenReturn(Optional.of(new Member(id, role)));
		when(workspaces.findById(WS)).thenReturn(Optional.of(withId(new Workspace("Space", kind), WS)));
	}

	private static Workspace withId(Workspace workspace, Long id) {
		ReflectionTestUtils.setField(workspace, "id", id);
		return workspace;
	}

}
