package bg.tues.offload.execution.service;

import bg.tues.offload.run.domain.Attempt;
import bg.tues.offload.run.domain.Result;
import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.Step;
import java.util.List;
import java.util.Map;

/**
 * Everything a machine needs to execute one attempt.
 *
 * @param files  the snapshot: path → SHA-256
 * @param inputs outputs of the steps it requires
 */
public record Assignment(Run run, Step step, Attempt attempt, Map<String, String> files, List<Result> inputs) {
}
