package bg.tues.offload.run.service;

import bg.tues.offload.run.domain.ResultMode;
import bg.tues.offload.run.domain.StepDraft;
import java.util.List;
import java.util.UUID;

/** Everything a client sends to propose a run (mirrors docs/example-plan.json). */
public record CreateRunCommand(String projectId, String snapshotId, UUID requestKey, String goal,
		ResultMode resultMode, List<StepDraft> steps) {
}
