package bg.tues.offload.machine.service;

import bg.tues.offload.common.error.ConflictException;
import bg.tues.offload.common.error.ForbiddenException;
import bg.tues.offload.common.error.NotFoundException;
import bg.tues.offload.machine.MachineProperties;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.MachineId;
import bg.tues.offload.machine.domain.MachineKey;
import bg.tues.offload.machine.domain.MachineResources;
import bg.tues.offload.machine.domain.ResourceRequirements;
import bg.tues.offload.machine.repository.MachineRepository;
import bg.tues.offload.workspace.domain.Member;
import bg.tues.offload.workspace.service.WorkspaceService;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases for machines: registration, heartbeats, enabling/disabling and the
 * "can it take this step now?" check that scheduling builds on.
 */
@Service
public class MachineService {

	private final MachineRepository machines;
	private final WorkspaceService workspaces;
	private final Clock clock;
	private final MachineProperties properties;

	public MachineService(MachineRepository machines, WorkspaceService workspaces, Clock clock,
			MachineProperties properties) {
		this.machines = machines;
		this.workspaces = workspaces;
		this.clock = clock;
		this.properties = properties;
	}

	@Transactional
	public Machine register(Long ws, String actor, String name, MachineResources resources) {
		requireMachineManager(ws, actor);
		MachineId id = new MachineId(ws, name);
		if (machines.existsById(id)) {
			throw new ConflictException("Machine '%s' is already registered".formatted(id.getName()));
		}
		return machines.save(new Machine(id, resources, clock.instant()));
	}

	/**
	 * Heartbeat with the currently free resources. Any member may report from the coordinator's own
	 * computer. A machine that comes over a network can report only for itself (see MachineDoor).
	 */
	@Transactional
	public Machine reportResources(Long ws, String actor, String name, MachineResources resources) {
		workspaces.requireMember(ws, actor);
		Machine machine = findMachine(ws, name);
		machine.reportResources(resources, clock.instant());
		return machine;
	}

	@Transactional
	public Machine disable(Long ws, String actor, String name) {
		requireMachineManager(ws, actor);
		Machine machine = findMachine(ws, name);
		machine.disable();
		return machine;
	}

	@Transactional
	public Machine enable(Long ws, String actor, String name) {
		requireMachineManager(ws, actor);
		Machine machine = findMachine(ws, name);
		machine.enable();
		return machine;
	}

	/** Creates the machine if it is new. A second key replaces the first one. */
	@Transactional
	public MachineKey issueKey(Long ws, String actor, String name) {
		requireMachineManager(ws, actor);
		MachineId id = new MachineId(ws, name);
		Machine machine = machines.findById(id).orElseGet(() -> machines.save(Machine.expected(id)));
		return machine.issueKey(actor);
	}

	/** The machine is cut off at once. Its history stays. */
	@Transactional
	public void removeKey(Long ws, String actor, String name) {
		requireMachineManager(ws, actor);
		findMachine(ws, name).removeKey();
	}

	/** The machine that owns this key, or nothing for a wrong or removed one. */
	@Transactional(readOnly = true)
	public Optional<Machine> authenticate(MachineKey key) {
		return machines.findById(new MachineId(key.workspace(), key.machine())).filter(machine -> machine.accepts(key));
	}

	@Transactional(readOnly = true)
	public List<Machine> list(Long ws, String actor) {
		workspaces.requireMember(ws, actor);
		return machines.findByIdWsOrderByIdNameAsc(ws);
	}

	@Transactional(readOnly = true)
	public Machine get(Long ws, String actor, String name) {
		workspaces.requireMember(ws, actor);
		return findMachine(ws, name);
	}

	/** Why the machine cannot take a step with these requirements now; empty if it can. */
	@Transactional(readOnly = true)
	public List<String> checkAvailability(Long ws, String actor, String name, ResourceRequirements required) {
		workspaces.requireMember(ws, actor);
		return findMachine(ws, name).unmetRequirements(required, clock.instant(), properties.staleAfter());
	}

	/** All machines of the workspace, for modules (runs, scheduling) that already checked membership. */
	@Transactional(readOnly = true)
	public List<Machine> findAll(Long ws) {
		return machines.findByIdWsOrderByIdNameAsc(ws);
	}

	/** Locks the machine for the rest of the caller's transaction (execution: one step at a time). */
	@Transactional
	public Machine lock(Long ws, String name) {
		return machines.findLocked(new MachineId(ws, name))
				.orElseThrow(() -> new NotFoundException("Machine '%s' not found".formatted(name)));
	}

	private void requireMachineManager(Long ws, String actor) {
		Member member = workspaces.requireMember(ws, actor);
		if (!member.getRole().canManageMachines()) {
			throw new ForbiddenException("Role %s cannot manage machines".formatted(member.getRole()));
		}
	}

	private Machine findMachine(Long ws, String name) {
		return machines.findById(new MachineId(ws, name))
				.orElseThrow(() -> new NotFoundException("Machine '%s' not found".formatted(name)));
	}

}
