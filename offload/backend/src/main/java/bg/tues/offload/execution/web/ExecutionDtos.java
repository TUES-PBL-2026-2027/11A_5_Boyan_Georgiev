package bg.tues.offload.execution.web;

import bg.tues.offload.common.web.Identifiers;
import bg.tues.offload.execution.service.Assignment;
import bg.tues.offload.execution.service.Completion;
import bg.tues.offload.run.domain.AttemptState;
import bg.tues.offload.run.domain.ResultKind;
import bg.tues.offload.run.domain.ResultMode;
import bg.tues.offload.run.domain.StepKind;
import bg.tues.offload.run.domain.StepSpec;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The contract between the coordinator and the worker on each machine. */
public final class ExecutionDtos {

	private ExecutionDtos() {
	}

	/** {@code claimKey} is chosen by the worker and written to its disk before the request. */
	public record ClaimRequest(@NotNull UUID claimKey) {
	}

	/** An output of an earlier step, placed in {@code inputs/<seq>/<name>}. */
	public record InputDto(int seq, String name, String sha) {
	}

	public record AssignmentResponse(UUID runId, int seq, int attempt, UUID claimKey, String goal, ResultMode resultMode,
			StepKind kind, StepSpec spec, Instant leaseUntil, Map<String, String> files, List<InputDto> inputs) {

		static AssignmentResponse from(Assignment assignment) {
			return new AssignmentResponse(assignment.run().getId().getId(), assignment.step().getSeq(),
					assignment.attempt().getNo(), assignment.attempt().getClaimKey(), assignment.run().getGoal(),
					assignment.run().getResultMode(), assignment.step().getKind(), assignment.step().getSpec(),
					assignment.attempt().getLeaseUntil(), assignment.files(),
					assignment.inputs().stream()
							.map(input -> new InputDto(input.getId().getSeq(), input.getName(), input.getSha())).toList());
		}

	}

	public record RenewResponse(boolean cancelRequested) {
	}

	public record OutputDto(@NotBlank String name, @NotNull ResultKind kind,
			@NotNull @Pattern(regexp = Identifiers.SHA256_PATTERN) String sha) {
	}

	public record CompleteRequest(@NotNull UUID claimKey, @NotNull AttemptState state, Integer exitCode,
			@Size(max = 2000) String detail, List<@NotNull @Valid OutputDto> outputs) {

		Completion toDomain() {
			return new Completion(state, exitCode, detail, outputs == null ? List.of()
					: outputs.stream().map(o -> new Completion.Output(o.name(), o.kind(), o.sha())).toList());
		}

	}

}
