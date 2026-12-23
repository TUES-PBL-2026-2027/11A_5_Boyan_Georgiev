package bg.tues.offload.workspace.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Objects;

/** An actor (person or agent identity) with a role inside one workspace. */
@Entity
@Table(name = "member")
public class Member {

	@EmbeddedId
	private MemberId id;

	@Column(nullable = false)
	private Role role;

	/** Required by JPA; use {@link #Member(MemberId, Role)} in code. */
	protected Member() {
	}

	public Member(MemberId id, Role role) {
		this.id = Objects.requireNonNull(id, "id");
		this.role = Objects.requireNonNull(role, "role");
	}

	public MemberId getId() {
		return id;
	}

	public Long getWorkspaceId() {
		return id.getWs();
	}

	public String getActor() {
		return id.getActor();
	}

	public Role getRole() {
		return role;
	}

}
