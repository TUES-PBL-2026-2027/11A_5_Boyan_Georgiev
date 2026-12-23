package bg.tues.offload.machine.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/**
 * Composite primary key of {@code machine}: (workspace, name). The schema calls the second
 * column {@code id}; it is a human-readable name such as "laptop", unique per workspace,
 * so two workspaces can each have their own "laptop".
 */
@Embeddable
public class MachineId implements Serializable {

	@Column(name = "ws")
	private Long ws;

	@Column(name = "id")
	private String name;

	/** Required by JPA. */
	protected MachineId() {
	}

	public MachineId(Long ws, String name) {
		this.ws = Objects.requireNonNull(ws, "ws");
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("Machine name must not be blank");
		}
		this.name = name.strip();
	}

	public Long getWs() {
		return ws;
	}

	public String getName() {
		return name;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof MachineId that && Objects.equals(ws, that.ws) && Objects.equals(name, that.name);
	}

	@Override
	public int hashCode() {
		return Objects.hash(ws, name);
	}

	@Override
	public String toString() {
		return ws + "/" + name;
	}

}
