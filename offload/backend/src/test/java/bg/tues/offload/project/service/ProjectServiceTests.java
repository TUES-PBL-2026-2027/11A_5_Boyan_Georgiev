package bg.tues.offload.project.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bg.tues.offload.common.error.ConflictException;
import bg.tues.offload.common.error.ForbiddenException;
import bg.tues.offload.common.error.UnprocessableException;
import bg.tues.offload.project.domain.ObjectRef;
import bg.tues.offload.project.domain.ObjectRefId;
import bg.tues.offload.project.domain.Project;
import bg.tues.offload.project.domain.ProjectId;
import bg.tues.offload.project.domain.Snapshot;
import bg.tues.offload.project.domain.SnapshotId;
import bg.tues.offload.project.repository.ObjectRefRepository;
import bg.tues.offload.project.repository.ProjectRepository;
import bg.tues.offload.project.repository.SnapshotRepository;
import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.domain.MemberId;
import bg.tues.offload.workspace.domain.Role;
import bg.tues.offload.workspace.service.WorkspaceService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTests {

	private static final Long WS = 4L;
	private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
	private static final String SHA_A = "a".repeat(64);
	private static final String SHA_B = "b".repeat(64);
	private static final ProjectId VISION = new ProjectId(WS, "vision");

	@Mock
	private ProjectRepository projects;

	@Mock
	private ObjectRefRepository objects;

	@Mock
	private SnapshotRepository snapshots;

	@Mock
	private WorkspaceService workspaces;

	@Mock
	private ObjectStore store;

	private ProjectService service;

	@BeforeEach
	void setUp() {
		service = new ProjectService(projects, objects, snapshots, workspaces, store, Clock.fixed(NOW, ZoneOffset.UTC));
	}

	@Test
	void operatorCannotCreateProjects() {
		givenMember("maria", Role.OPERATOR);

		assertThatThrownBy(() -> service.createProject(WS, "maria", "vision", "Vision"))
				.isInstanceOf(ForbiddenException.class);
		verify(projects, never()).save(any());
	}

	@Test
	void projectIdIsUniqueInTheWorkspace() {
		givenMember("boyan", Role.OWNER);
		when(projects.existsById(VISION)).thenReturn(true);

		assertThatThrownBy(() -> service.createProject(WS, "boyan", "vision", "Vision"))
				.isInstanceOf(ConflictException.class);
	}

	@Test
	void registeringTheSameObjectAgainIsASafeRetry() {
		givenMember("maria", Role.OPERATOR);
		ObjectRef existing = new ObjectRef(new ObjectRefId(WS, SHA_A), 120, "cache://a");
		when(objects.findById(existing.getId())).thenReturn(Optional.of(existing));

		ObjectRegistration again = service.registerObject(WS, "maria", SHA_A, 120, "cache://elsewhere");

		assertThat(again.created()).isFalse();
		assertThat(again.object()).isSameAs(existing);
		assertThatThrownBy(() -> service.registerObject(WS, "maria", SHA_A, 121, "cache://a"))
				.isInstanceOf(ConflictException.class);
		verify(objects, never()).save(any());
	}

	@Test
	void snapshotNeedsEveryObjectRegisteredFirst() {
		givenMember("maria", Role.OPERATOR);
		when(projects.findById(VISION)).thenReturn(Optional.of(new Project(VISION, "Vision")));
		when(objects.findExistingShas(eq(WS), anyCollection())).thenReturn(List.of(SHA_A));

		assertThatThrownBy(() -> service.createSnapshot(WS, "maria", "vision", "S1",
				Map.of("a.py", SHA_A, "b.py", SHA_B)))
				.isInstanceOf(UnprocessableException.class)
				.hasMessageContaining(SHA_B);
		verify(snapshots, never()).save(any());
	}

	@Test
	void snapshotIsCreatedAtTheCurrentTimeAndNeverReplaced() {
		givenMember("maria", Role.OPERATOR);
		when(projects.findById(VISION)).thenReturn(Optional.of(new Project(VISION, "Vision")));
		when(objects.findExistingShas(eq(WS), anyCollection())).thenReturn(List.of(SHA_A));
		when(snapshots.save(any())).thenAnswer(call -> call.getArgument(0));

		Snapshot snapshot = service.createSnapshot(WS, "maria", "vision", "S1", Map.of("a.py", SHA_A));

		assertThat(snapshot.getCreatedAt()).isEqualTo(NOW);
		when(snapshots.existsById(new SnapshotId(VISION, "S1"))).thenReturn(true);
		assertThatThrownBy(() -> service.createSnapshot(WS, "maria", "vision", "S1", Map.of("a.py", SHA_A)))
				.isInstanceOf(ConflictException.class);
	}

	private void givenMember(String actor, Role role) {
		when(workspaces.requireMember(WS, actor)).thenReturn(new Member(new MemberId(WS, actor), role));
	}

}
