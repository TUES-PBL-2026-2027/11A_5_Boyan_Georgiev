package bg.tues.offload.execution.executor;

import bg.tues.offload.run.domain.StepSpec;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * One prepared step.
 *
 * @param directory a private folder with the files of the snapshot
 * @param home      an empty home folder, so programs do not see the owner's settings and keys
 * @param log       everything the program prints goes here
 * @param onStart   told about the process as soon as it exists
 */
public record StepWork(String goal, StepSpec spec, Path directory, Path home, Path log,
		Consumer<ProcessHandle> onStart) {
}
