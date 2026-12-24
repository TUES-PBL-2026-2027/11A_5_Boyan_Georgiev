package bg.tues.offload.scheduling.service;

import bg.tues.offload.machine.MachineProperties;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.service.MachineService;
import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.scheduling.domain.Placement;
import bg.tues.offload.scheduling.domain.PolicyType;
import bg.tues.offload.scheduling.domain.SchedulingContext;
import bg.tues.offload.scheduling.policy.SchedulingPolicy;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Places every step of a plan on a machine. Spring injects all {@link SchedulingPolicy}
 * beans; this class only decides which policy handles which step, so it never changes
 * when a policy is added (dependency inversion: it knows the interface, not the classes).
 */
@Service
public class SchedulerService {

	/** Used when the request does not choose: the documented algorithm, with its own fallback. */
	public static final PolicyType DEFAULT_POLICY = PolicyType.ESTIMATED_TIME;

	private final Map<PolicyType, SchedulingPolicy> policies = new EnumMap<>(PolicyType.class);
	private final MachineService machines;
	private final Clock clock;
	private final MachineProperties properties;

	public SchedulerService(List<SchedulingPolicy> policies, MachineService machines, Clock clock,
			MachineProperties properties) {
		for (SchedulingPolicy policy : policies) {
			if (this.policies.put(policy.type(), policy) != null) {
				throw new IllegalStateException("Two scheduling policies for " + policy.type());
			}
		}
		for (PolicyType type : PolicyType.values()) {
			if (!this.policies.containsKey(type)) {
				throw new IllegalStateException("No scheduling policy for " + type);
			}
		}
		this.machines = machines;
		this.clock = clock;
		this.properties = properties;
	}

	/**
	 * @param steps     the plan in topological order (as {@code RunPlan} returns them)
	 * @param automatic the policy for steps without a machine; {@code null} means {@link #DEFAULT_POLICY}
	 */
	@Transactional(readOnly = true)
	public Schedule schedule(Long ws, List<StepDraft> steps, PolicyType automatic) {
		PolicyType policyType = automatic == null ? DEFAULT_POLICY : automatic;
		if (!policyType.isAutomatic()) {
			throw new IllegalArgumentException("MANUAL is chosen per step by naming its machine");
		}
		List<Machine> available = machines.findAll(ws);
		SchedulingContext context = new SchedulingContext(ws, clock.instant(), properties.staleAfter());
		List<Placement> placements = new ArrayList<>();
		for (StepDraft step : steps) {
			SchedulingPolicy policy = policies.get(step.machine() != null ? PolicyType.MANUAL : policyType);
			Placement placement = policy.selectMachine(step, available, context);
			if (placement.isPossible()) {
				// Unknown duration counts as the full timeout: pessimistic, but never zero.
				Duration work = placement.estimate() != null ? placement.estimate()
						: Duration.ofSeconds(step.spec().timeoutSeconds());
				context.recordPlacement(placement.machine(), work);
			}
			placements.add(placement);
		}
		return new Schedule(placements);
	}

}
