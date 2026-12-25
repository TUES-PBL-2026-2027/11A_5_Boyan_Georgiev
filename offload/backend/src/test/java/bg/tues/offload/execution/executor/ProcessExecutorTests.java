package bg.tues.offload.execution.executor;

import static org.assertj.core.api.Assertions.assertThat;

import bg.tues.offload.run.domain.AttemptState;
import bg.tues.offload.run.domain.StepSpec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Runs real small programs, because process handling cannot be checked with mocks. */
@EnabledOnOs({ OS.LINUX, OS.MAC })
@Timeout(30)
class ProcessExecutorTests {

	@TempDir
	private Path temp;

	private final ProcessExecutor executor = new ProcessExecutor();
	private final AtomicReference<ProcessHandle> started = new AtomicReference<>();

	@BeforeEach
	void setUp() throws IOException {
		Files.createDirectories(temp.resolve("files"));
		Files.createDirectories(temp.resolve("home"));
	}

	@Test
	void runsInItsFolderAndKeepsTheOutput() throws Exception {
		StepOutcome outcome = executor.execute(work(10, "sh", "-c", "echo hello; echo problem >&2; echo 1 > out.txt"));

		assertThat(outcome).isEqualTo(new StepOutcome(AttemptState.SUCCEEDED, 0, null));
		assertThat(temp.resolve("log.txt")).hasContent("hello\nproblem\n");
		assertThat(temp.resolve("files/out.txt")).exists();
	}

	@Test
	void reportsTheExitCodeOfAFailedProgram() throws Exception {
		StepOutcome outcome = executor.execute(work(10, "sh", "-c", "exit 3"));

		assertThat(outcome.state()).isEqualTo(AttemptState.FAILED);
		assertThat(outcome.exitCode()).isEqualTo(3);
	}

	@Test
	void aProgramThatDoesNotExistIsAFailedStep() throws Exception {
		StepOutcome outcome = executor.execute(work(10, "no-such-program"));

		assertThat(outcome.state()).isEqualTo(AttemptState.FAILED);
		assertThat(outcome.detail()).contains("no-such-program");
	}

	@Test
	void doesNotPassOnTheEnvironmentOfTheOwner() throws Exception {
		executor.execute(work(10, "env"));

		assertThat(Files.readAllLines(temp.resolve("log.txt")))
				.contains("HOME=" + temp.resolve("home"))
				.allMatch(line -> line.matches("(PATH|LANG|LC_ALL|TMPDIR|TEMP|TMP|HOME|USERPROFILE|PWD|SHLVL|_)=.*"));
	}

	@Test
	void theTimeLimitStopsTheWholeProcessTree() throws Exception {
		StepOutcome outcome = executor.execute(work(1, "sh", "-c", "sleep 60 & echo $!; wait"));

		assertThat(outcome.state()).isEqualTo(AttemptState.FAILED);
		assertThat(outcome.detail()).contains("time limit");
		long child = Long.parseLong(Files.readString(temp.resolve("log.txt")).strip());
		assertThat(ProcessHandle.of(child).filter(ProcessHandle::isAlive)).isEmpty();
	}

	@Test
	void cancelStopsTheProgram() throws Exception {
		CompletableFuture<StepOutcome> outcome = CompletableFuture.supplyAsync(() -> {
			try {
				return executor.execute(work(60, "sleep", "60"));
			}
			catch (IOException | InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
		});
		while (started.get() == null) {
			Thread.sleep(Duration.ofMillis(10));
		}
		executor.cancel();

		assertThat(outcome.get(10, TimeUnit.SECONDS).state()).isEqualTo(AttemptState.CANCELLED);
		assertThat(started.get().isAlive()).isFalse();
	}

	@Test
	void theAgentGetsTheGoalAndTheExpectedFiles() throws Exception {
		StepOutcome outcome = new AgentExecutor(List.of("echo")).execute(work(10));

		assertThat(outcome.state()).isEqualTo(AttemptState.SUCCEEDED);
		assertThat(temp.resolve("log.txt")).content().contains("Goal: Compare", "create these files: out.txt");
	}

	@Test
	void withoutAConfiguredAgentTheStepFailsClearly() throws Exception {
		StepOutcome outcome = new AgentExecutor(List.of()).execute(work(10));

		assertThat(outcome.state()).isEqualTo(AttemptState.FAILED);
		assertThat(outcome.detail()).contains("no AI agent");
	}

	private StepWork work(int seconds, String... command) {
		return new StepWork("Compare", new StepSpec("test", List.of(command), null, seconds, null, List.of("out.txt")),
				temp.resolve("files"), temp.resolve("home"), temp.resolve("log.txt"), started::set);
	}

}
