package bg.tues.offload.project.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * An immutable version of a project: which file (path) has which content (SHA-256).
 * A run always points to one snapshot, so every machine works on exactly the same code,
 * even if the developer keeps editing. There are no methods that change a snapshot.
 */
@Entity
@Table(name = "snapshot")
public class Snapshot {

	@EmbeddedId
	private SnapshotId id;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	/** Rows of {@code snapshot_file}: path → sha. Always loaded: the file list is what a snapshot is. */
	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "snapshot_file", joinColumns = {
			@JoinColumn(name = "ws", referencedColumnName = "ws"),
			@JoinColumn(name = "project_id", referencedColumnName = "project_id"),
			@JoinColumn(name = "snapshot_id", referencedColumnName = "id") })
	@MapKeyColumn(name = "path")
	@Column(name = "sha", nullable = false)
	private Map<String, String> files = new HashMap<>();

	/** Required by JPA. */
	protected Snapshot() {
	}

	public Snapshot(SnapshotId id, Map<String, String> files, Instant createdAt) {
		this.id = Objects.requireNonNull(id, "id");
		this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
		if (files == null || files.isEmpty()) {
			throw new IllegalArgumentException("A snapshot must contain at least one file");
		}
		files.forEach((path, sha) -> this.files.put(ProjectPath.requireRelative(path), Sha256.require(sha)));
	}

	public SnapshotId getId() {
		return id;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	/** The files sorted by path, read-only. */
	public Map<String, String> getFiles() {
		return Collections.unmodifiableMap(new TreeMap<>(files));
	}

}
