package bg.tues.offload.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import bg.tues.offload.machine.domain.MachineId;
import bg.tues.offload.machine.domain.MachineKey;
import bg.tues.offload.run.domain.ResultKind;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkerConfigTests {

	@Test
	void readsOptionsAndFillsInDefaults() {
		WorkerConfig config = WorkerConfig.parse("--workspace=7", "--actor=boyan", "--name=gpu", "--environments=cuda12, d4",
				"--agent=claude -p");

		assertThat(config.server()).isEqualTo(URI.create("http://localhost:8080"));
		assertThat(config.workspace()).isEqualTo(7);
		assertThat(config.environments()).containsExactly("cuda12", "d4");
		assertThat(config.agentCommand()).containsExactly("claude", "-p");
		assertThat(config.allows("anything")).isTrue();
	}

	@Test
	void aKeySaysWhoTheMachineIs(@TempDir Path folder) throws Exception {
		MachineKey key = MachineKey.create(new MachineId(7L, "gpu"));
		Path file = Files.writeString(folder.resolve("machine.key"), key.text() + "\n");

		WorkerConfig config = WorkerConfig.parse("--key-file=" + file);

		assertThat(config.key()).isEqualTo(key);
		assertThat(config.workspace()).isEqualTo(7);
		assertThat(config.name()).isEqualTo("gpu");
		assertThat(config.server()).isEqualTo(URI.create("http://localhost:8081"));
		assertThatIllegalArgumentException().isThrownBy(() -> WorkerConfig.parse("--key-file=" + file, "--name=other"));
		assertThatIllegalArgumentException().isThrownBy(() -> WorkerConfig.parse("--key-file=" + folder.resolve("none")));
	}

	@Test
	void theOwnerCanLimitTheProfiles() {
		WorkerConfig config = WorkerConfig.parse("--workspace=7", "--actor=boyan", "--profiles=vision-eval-v1");

		assertThat(config.allows("vision-eval-v1")).isTrue();
		assertThat(config.allows("other")).isFalse();
	}

	@Test
	void refusesMissingAndUnknownOptions() {
		assertThatIllegalArgumentException().isThrownBy(() -> WorkerConfig.parse("--actor=boyan"));
		assertThatIllegalArgumentException().isThrownBy(() -> WorkerConfig.parse("--workspace=1", "--actor=b", "--nmae=x"))
				.withMessageContaining("nmae");
	}

	@Test
	void readsTheAnswerOfNvidiaSmi() {
		assertThat(ResourceProbe.parseGpus("NVIDIA GeForce RTX 4090, 22528\nNVIDIA A2, [N/A]\n"))
				.containsExactly(new ResourceProbe.Gpu("NVIDIA GeForce RTX 4090", 22528));
	}

	@Test
	void theStateSurvivesARestart(@TempDir Path folder) throws Exception {
		Path file = folder.resolve("claim.json");
		assertThat(ClaimState.load(file)).isEmpty();
		ClaimState state = ClaimState.fresh().received(new ClaimState.Work(UUID.randomUUID(), 1, 2))
				.running(ProcessHandle.current());
		state.save(file);

		ClaimState loaded = ClaimState.load(file).orElseThrow();
		assertThat(loaded).isEqualTo(state);
		assertThat(loaded.survivingProcess()).contains(ProcessHandle.current());
	}

	@Test
	void aReusedProcessNumberIsNotOurProcess() {
		ClaimState state = new ClaimState(UUID.randomUUID(), null, true, ProcessHandle.current().pid(),
				Instant.EPOCH);

		assertThat(state.survivingProcess()).isEmpty();
	}

	@Test
	void recognisesKindsOfResultsByName() {
		assertThat(List.of("metrics.json", "a/fix.patch", "summary.md", "model.bin")).extracting(Worker::kindOf)
				.containsExactly(ResultKind.METRICS, ResultKind.PATCH, ResultKind.SUMMARY, ResultKind.FILE);
	}

}
