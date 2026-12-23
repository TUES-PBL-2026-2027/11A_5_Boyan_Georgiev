package bg.tues.offload.workspace.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;

/**
 * A personal or enterprise space. Every machine, project and run belongs to exactly one
 * workspace, which is why the other tables use {@code (ws, id)} as their primary key.
 */
@Entity
@Table(name = "workspace")
public class Workspace {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private WorkspaceKind kind;

	/** Required by JPA; use {@link #Workspace(String, WorkspaceKind)} in code. */
	protected Workspace() {
	}

	public Workspace(String name, WorkspaceKind kind) {
		this.name = requireName(name);
		this.kind = Objects.requireNonNull(kind, "kind");
	}

	public void rename(String newName) {
		this.name = requireName(newName);
	}

	private static String requireName(String name) {
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("Workspace name must not be blank");
		}
		return name.strip();
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public WorkspaceKind getKind() {
		return kind;
	}

}
