package bg.tues.offload.worker;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the worker must still know after a crash or a restart, saved to disk before every
 * important action. The claim key is saved before asking for work, so a step whose assignment
 * got lost on the way is received again instead of being stuck.
 *
 * @param work    the received attempt, or {@code null} while nothing was received
 * @param started the program was (or was about to be) started, so it must not run a second time
 */
record ClaimState(UUID claimKey, Work work, boolean started, Long pid, Instant processStart) {

	record Work(UUID runId, int seq, int attempt) {
	}

	private static final JsonMapper JSON = JsonMapper.builder().build();

	static ClaimState fresh() {
		return new ClaimState(UUID.randomUUID(), null, false, null, null);
	}

	ClaimState received(Work received) {
		return new ClaimState(claimKey, received, false, null, null);
	}

	ClaimState starting() {
		return new ClaimState(claimKey, work, true, null, null);
	}

	ClaimState running(ProcessHandle process) {
		return new ClaimState(claimKey, work, true, process.pid(), process.info().startInstant().orElse(null));
	}

	/** The process of this claim, if it survived. The start time protects against a reused number. */
	Optional<ProcessHandle> survivingProcess() {
		return Optional.ofNullable(pid).flatMap(ProcessHandle::of).filter(ProcessHandle::isAlive)
				.filter(process -> processStart != null
						&& processStart.equals(process.info().startInstant().orElse(null)));
	}

	void save(Path file) throws IOException {
		Path next = file.resolveSibling(file.getFileName() + ".new");
		Files.writeString(next, JSON.writeValueAsString(this));
		Files.move(next, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
	}

	static Optional<ClaimState> load(Path file) throws IOException {
		return Files.exists(file) ? Optional.of(JSON.readValue(Files.readString(file), ClaimState.class)) : Optional.empty();
	}

}
