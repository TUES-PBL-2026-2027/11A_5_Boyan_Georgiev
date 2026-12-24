package bg.tues.offload.project.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Objects;

/**
 * A stored blob of bytes, named by its SHA-256. The bytes themselves live outside the
 * database (on a machine or in a cache); {@code locator} says where. Objects are scoped to a
 * workspace: knowing a hash never gives access to another team's files.
 */
@Entity
@Table(name = "object_ref")
public class ObjectRef {

	@EmbeddedId
	private ObjectRefId id;

	@Column(name = "byte_count", nullable = false)
	private long byteCount;

	@Column(nullable = false)
	private String locator;

	/** Required by JPA. */
	protected ObjectRef() {
	}

	public ObjectRef(ObjectRefId id, long byteCount, String locator) {
		this.id = Objects.requireNonNull(id, "id");
		if (byteCount < 0) {
			throw new IllegalArgumentException("Byte count must not be negative");
		}
		if (locator == null || locator.isBlank()) {
			throw new IllegalArgumentException("Locator must not be blank");
		}
		this.byteCount = byteCount;
		this.locator = locator.strip();
	}

	/**
	 * Registering the same hash again is harmless if it describes the same bytes. The same
	 * hash with a different size means the client computed something wrong.
	 */
	public boolean describesSameBytes(long otherByteCount) {
		return byteCount == otherByteCount;
	}

	public ObjectRefId getId() {
		return id;
	}

	public String getSha() {
		return id.getSha();
	}

	public long getByteCount() {
		return byteCount;
	}

	public String getLocator() {
		return locator;
	}

}
