package bg.tues.offload.project.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SnapshotTests {

	static final String SHA_A = "a".repeat(64);
	static final String SHA_B = "b".repeat(64);
	private static final SnapshotId ID = new SnapshotId(new ProjectId(1L, "vision"), "S17");
	private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");

	@Test
	void keepsFilesSortedAndCannotBeChangedFromOutside() {
		Map<String, String> files = new HashMap<>(Map.of("src/b.py", SHA_B, "src/a.py", SHA_A));
		Snapshot snapshot = new Snapshot(ID, files, NOW);
		files.put("src/c.py", SHA_A);

		assertThat(snapshot.getFiles()).containsExactly(Map.entry("src/a.py", SHA_A), Map.entry("src/b.py", SHA_B));
		assertThatThrownBy(() -> snapshot.getFiles().put("x", SHA_A)).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void rejectsEmptySnapshotsBadPathsAndBadHashes() {
		assertThatThrownBy(() -> new Snapshot(ID, Map.of(), NOW)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Snapshot(ID, Map.of("../x", SHA_A), NOW))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Snapshot(ID, Map.of("x", "ABC"), NOW))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("SHA-256");
	}

	@Test
	void sameHashWithAnotherSizeIsNotTheSameObject() {
		ObjectRef object = new ObjectRef(new ObjectRefId(1L, SHA_A), 100, "machine://desktop/cache/aaa");

		assertThat(object.describesSameBytes(100)).isTrue();
		assertThat(object.describesSameBytes(101)).isFalse();
	}

}
