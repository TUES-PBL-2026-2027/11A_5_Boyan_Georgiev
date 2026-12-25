package bg.tues.offload.run.service;

import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.RunProgress;

/** One row in the list of runs. */
public record RunOverview(Run run, RunProgress progress) {
}
