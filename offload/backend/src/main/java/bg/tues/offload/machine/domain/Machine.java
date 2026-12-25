package bg.tues.offload.machine.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A computer that can run steps for one workspace. Its state changes only through
 * methods ({@link #reportResources}, {@link #disable}, {@link #enable}), never through
 * setters, so the object itself keeps the rules (no negative resources, no going back in time).
 */
@Entity
@DynamicUpdate // write only what changed: a heartbeat must not undo a pause or a removed key sent at the same moment
@Table(name = "machine")
public class Machine {

	@EmbeddedId
	private MachineId id;

	@Column(nullable = false)
	private boolean enabled;

	@Column(name = "last_seen", nullable = false)
	private Instant lastSeen;

	@Column(name = "cpu_free", nullable = false)
	private BigDecimal cpuFree;

	@Column(name = "ram_free_mib", nullable = false)
	private long ramFreeMib;

	/** PostgreSQL {@code jsonb} array of {@link GpuInfo}. */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false)
	private List<GpuInfo> gpus = new ArrayList<>();

	/** PostgreSQL {@code text[]}. */
	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(nullable = false)
	private List<String> environments = new ArrayList<>();

	/** SHA-256 of the machine's key, or {@code null} if it has none. */
	@Column(name = "key_hash")
	private String keyHash;

	@Column(name = "key_created_by")
	private String keyCreatedBy;

	/** Required by JPA; use {@link #Machine(MachineId, MachineResources, Instant)} in code. */
	protected Machine() {
	}

	/** A newly registered machine is enabled and counts as seen at {@code registeredAt}. */
	public Machine(MachineId id, MachineResources resources, Instant registeredAt) {
		this.id = Objects.requireNonNull(id, "id");
		this.enabled = true;
		this.lastSeen = Objects.requireNonNull(registeredAt, "registeredAt");
		apply(resources);
	}

	/** A machine that is expected but has not reported yet: it has no resources and counts as silent. */
	public static Machine expected(MachineId id) {
		return new Machine(id, new MachineResources(BigDecimal.ZERO, 0, List.of(), List.of()), Instant.EPOCH);
	}

	public boolean hasReported() {
		return lastSeen.isAfter(Instant.EPOCH);
	}

	/** Gives the machine a new key; the old one stops working. The returned value is not kept anywhere. */
	public MachineKey issueKey(String actor) {
		MachineKey key = MachineKey.create(id);
		keyHash = key.hash();
		keyCreatedBy = Objects.requireNonNull(actor, "actor");
		return key;
	}

	public void removeKey() {
		keyHash = null;
		keyCreatedBy = null;
	}

	public boolean hasKey() {
		return keyHash != null;
	}

	/** Compares in constant time, so the answer does not reveal how much of the key was right. */
	public boolean accepts(MachineKey key) {
		return keyHash != null && MessageDigest.isEqual(keyHash.getBytes(StandardCharsets.US_ASCII),
				key.hash().getBytes(StandardCharsets.US_ASCII));
	}

	/** Who connected the machine. It works in the workspace only while this person is a member. */
	public String getKeyCreatedBy() {
		return keyCreatedBy;
	}

	/**
	 * A heartbeat: the machine reports what is free now. A report older than the last one
	 * is ignored, so a delayed message never moves the machine's state back in time.
	 *
	 * @return {@code true} if the report was applied
	 */
	public boolean reportResources(MachineResources resources, Instant reportedAt) {
		Objects.requireNonNull(reportedAt, "reportedAt");
		if (reportedAt.isBefore(lastSeen)) {
			return false;
		}
		apply(resources);
		lastSeen = reportedAt;
		return true;
	}

	/** An admin takes the machine out of scheduling; it keeps reporting, but gets no new work. */
	public void disable() {
		enabled = false;
	}

	public void enable() {
		enabled = true;
	}

	/**
	 * Can this machine take a step with these requirements right now? The database schema
	 * does not prevent work on a disabled or empty machine, so this check is the guard.
	 */
	public boolean canAccept(ResourceRequirements required, Instant now, Duration staleAfter) {
		return unmetRequirements(required, now, staleAfter).isEmpty();
	}

	/**
	 * Every reason why the machine cannot take the step, in human-readable form, so the
	 * user sees why a machine was skipped. An empty list means it can.
	 */
	public List<String> unmetRequirements(ResourceRequirements required, Instant now, Duration staleAfter) {
		List<String> reasons = new ArrayList<>();
		if (!enabled) {
			reasons.add("machine is disabled");
		}
		if (lastSeen.isBefore(now.minus(staleAfter))) {
			reasons.add("no heartbeat for more than " + staleAfter.toSeconds() + " s");
		}
		if (cpuFree.compareTo(required.cpu()) < 0) {
			reasons.add("needs %s free CPU cores, has %s".formatted(required.cpu().toPlainString(), cpuFree.toPlainString()));
		}
		if (ramFreeMib < required.ramMib()) {
			reasons.add("needs %d MiB free RAM, has %d".formatted(required.ramMib(), ramFreeMib));
		}
		if (required.vramMib() > 0 && gpus.stream().noneMatch(gpu -> gpu.vramFreeMib() >= required.vramMib())) {
			reasons.add("needs a GPU with %d MiB free VRAM".formatted(required.vramMib()));
		}
		List<String> missing = required.environments().stream().filter(env -> !environments.contains(env)).toList();
		if (!missing.isEmpty()) {
			reasons.add("missing environments: " + String.join(", ", missing));
		}
		return reasons;
	}

	private void apply(MachineResources resources) {
		Objects.requireNonNull(resources, "resources");
		cpuFree = resources.cpuFree();
		ramFreeMib = resources.ramFreeMib();
		gpus = new ArrayList<>(resources.gpus());
		environments = new ArrayList<>(resources.environments());
	}

	public MachineId getId() {
		return id;
	}

	public Long getWorkspaceId() {
		return id.getWs();
	}

	public String getName() {
		return id.getName();
	}

	public boolean isEnabled() {
		return enabled;
	}

	public Instant getLastSeen() {
		return lastSeen;
	}

	public MachineResources getResources() {
		return new MachineResources(cpuFree, ramFreeMib, gpus, environments);
	}

}
