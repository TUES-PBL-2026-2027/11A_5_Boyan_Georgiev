package bg.tues.offload.machine.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bg.tues.offload.common.error.ConflictException;
import bg.tues.offload.common.error.ForbiddenException;
import bg.tues.offload.common.error.NotFoundException;
import bg.tues.offload.machine.MachineProperties;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.MachineId;
import bg.tues.offload.machine.domain.MachineResources;
import bg.tues.offload.machine.domain.ResourceRequirements;
import bg.tues.offload.machine.repository.MachineRepository;
import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.domain.MemberId;
import bg.tues.offload.workspace.domain.Role;
import bg.tues.offload.workspace.service.WorkspaceService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** MachineService rules with mocked collaborators and a fixed clock. */
@ExtendWith(MockitoExtension.class)
class MachineServiceTests {

	private static final Long WS = 3L;
	private static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");
	private static final MachineResources RESOURCES = new MachineResources(new BigDecimal("4"), 8192, List.of(),
			List.of("java21"));

	@Mock
	private MachineRepository machines;

	@Mock
	private WorkspaceService workspaces;

	private MachineService service;

	@BeforeEach
	void setUp() {
		service = new MachineService(machines, workspaces, Clock.fixed(NOW, ZoneOffset.UTC),
				new MachineProperties(Duration.ofSeconds(30), 0));
	}

	@Test
	void adminRegistersMachineSeenNow() {
		givenMember("ivan", Role.ADMIN);
		when(machines.save(any())).thenAnswer(call -> call.getArgument(0));

		Machine machine = service.register(WS, "ivan", "desktop", RESOURCES);

		assertThat(machine.getId()).isEqualTo(new MachineId(WS, "desktop"));
		assertThat(machine.isEnabled()).isTrue();
		assertThat(machine.getLastSeen()).isEqualTo(NOW);
	}

	@Test
	void operatorCannotRegisterOrDisableMachines() {
		givenMember("maria", Role.OPERATOR);

		assertThatThrownBy(() -> service.register(WS, "maria", "desktop", RESOURCES))
				.isInstanceOf(ForbiddenException.class);
		assertThatThrownBy(() -> service.disable(WS, "maria", "desktop"))
				.isInstanceOf(ForbiddenException.class);
		verify(machines, never()).save(any());
	}

	@Test
	void registeringTheSameNameTwiceIsAConflict() {
		givenMember("boyan", Role.OWNER);
		when(machines.existsById(new MachineId(WS, "desktop"))).thenReturn(true);

		assertThatThrownBy(() -> service.register(WS, "boyan", "desktop", RESOURCES))
				.isInstanceOf(ConflictException.class);
	}

	@Test
	void heartbeatStoresResourcesWithTheCurrentTime() {
		givenMember("maria", Role.OPERATOR);
		Machine machine = givenMachine("desktop", NOW.minusSeconds(120));
		MachineResources busy = new MachineResources(new BigDecimal("0.5"), 512, List.of(), List.of("java21"));

		service.reportResources(WS, "maria", "desktop", busy);

		assertThat(machine.getLastSeen()).isEqualTo(NOW);
		assertThat(machine.getResources()).isEqualTo(busy);
	}

	@Test
	void availabilityUsesTheClockAndTheConfiguredTimeout() {
		givenMember("maria", Role.OPERATOR);
		givenMachine("desktop", NOW.minusSeconds(45));

		assertThat(service.checkAvailability(WS, "maria", "desktop", ResourceRequirements.none()))
				.containsExactly("no heartbeat for more than 30 s");
	}

	@Test
	void unknownMachineIsNotFound() {
		givenMember("boyan", Role.OWNER);
		when(machines.findById(new MachineId(WS, "ghost"))).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.enable(WS, "boyan", "ghost")).isInstanceOf(NotFoundException.class);
	}

	private void givenMember(String actor, Role role) {
		when(workspaces.requireMember(WS, actor)).thenReturn(new Member(new MemberId(WS, actor), role));
	}

	private Machine givenMachine(String name, Instant lastSeen) {
		Machine machine = new Machine(new MachineId(WS, name), RESOURCES, lastSeen);
		when(machines.findById(new MachineId(WS, name))).thenReturn(Optional.of(machine));
		return machine;
	}

}
