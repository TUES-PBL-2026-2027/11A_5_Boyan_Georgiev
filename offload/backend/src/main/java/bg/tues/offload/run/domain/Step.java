package bg.tues.offload.run.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One unit of work of a run, assigned to exactly one machine. A step may require earlier
 * steps to finish first; those links are the rows of the {@code dependency} table.
 */
@Entity
@Table(name = "step")
public class Step {

	@EmbeddedId
	private StepId id;

	@Column(name = "machine_id", nullable = false, updatable = false)
	private String machine;

	@Column(nullable = false, updatable = false)
	private StepKind kind;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false, updatable = false)
	private StepSpec spec;

	/** One by default. Only a human retry raises it; the plan itself never changes. */
	@Column(name = "attempts_allowed", nullable = false)
	private int attemptsAllowed = 1;

	/** Sequence numbers of the steps that must succeed before this one may start. */
	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "dependency", joinColumns = {
			@JoinColumn(name = "ws", referencedColumnName = "ws"),
			@JoinColumn(name = "run_id", referencedColumnName = "run_id"),
			@JoinColumn(name = "seq", referencedColumnName = "seq") })
	@Column(name = "requires_seq", nullable = false)
	private Set<Integer> requires = new HashSet<>();

	/** Required by JPA. */
	protected Step() {
	}

	public Step(StepId id, String machine, StepKind kind, StepSpec spec, Set<Integer> requires) {
		this.id = Objects.requireNonNull(id, "id");
		if (machine == null || machine.isBlank()) {
			throw new IllegalArgumentException("A step must be assigned to a machine");
		}
		this.machine = machine.strip();
		this.kind = Objects.requireNonNull(kind, "kind");
		this.spec = Objects.requireNonNull(spec, "spec");
		for (int required : requires == null ? Set.<Integer>of() : requires) {
			// Same rule as CHECK (requires_seq < seq): it also makes cycles impossible.
			if (required <= 0 || required >= id.getSeq()) {
				throw new IllegalArgumentException(
						"Step %d can only require earlier steps, not %d".formatted(id.getSeq(), required));
			}
			this.requires.add(required);
		}
	}

	public void allowAnotherAttempt() {
		attemptsAllowed++;
	}

	public int getAttemptsAllowed() {
		return attemptsAllowed;
	}

	public StepId getId() {
		return id;
	}

	public int getSeq() {
		return id.getSeq();
	}

	public String getMachine() {
		return machine;
	}

	public StepKind getKind() {
		return kind;
	}

	public StepSpec getSpec() {
		return spec;
	}

	public SortedSet<Integer> getRequires() {
		return Collections.unmodifiableSortedSet(new TreeSet<>(requires));
	}

}
