package bg.tues.offload.run.web;

import bg.tues.offload.common.web.Identifiers;
import bg.tues.offload.machine.domain.ResourceRequirements;
import bg.tues.offload.run.domain.Attempt;
import bg.tues.offload.run.domain.AttemptState;
import bg.tues.offload.run.domain.Result;
import bg.tues.offload.run.domain.ResultKind;
import bg.tues.offload.run.domain.ResultMode;
import bg.tues.offload.run.domain.Run;
import bg.tues.offload.run.domain.RunStatus;
import bg.tues.offload.run.domain.Step;
import bg.tues.offload.run.domain.StepDraft;
import bg.tues.offload.run.domain.StepKind;
import bg.tues.offload.run.domain.StepSpec;
import bg.tues.offload.run.domain.StepStatus;
import bg.tues.offload.run.service.CreateRunCommand;
import bg.tues.offload.run.service.RunDetails;
import bg.tues.offload.run.service.RunOverview;
import bg.tues.offload.scheduling.domain.Placement;
import bg.tues.offload.scheduling.domain.PolicyType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Request and response bodies of the run API. */
final class RunDtos {

	/** Used when a step does not say how long it may run. */
	static final int DEFAULT_TIMEOUT_SECONDS = 3600;

	private RunDtos() {
	}

	/** Every field is optional and means "needs nothing" when left out (Jackson 3 rejects missing primitives). */
	record ResourcesDto(
			@PositiveOrZero BigDecimal cpu,
			@PositiveOrZero Long ramMib,
			@PositiveOrZero Long vramMib,
			List<@NotBlank String> environments) {

		ResourceRequirements toDomain() {
			return new ResourceRequirements(Objects.requireNonNullElse(cpu, BigDecimal.ZERO),
					Objects.requireNonNullElse(ramMib, 0L), Objects.requireNonNullElse(vramMib, 0L), environments);
		}

		static ResourcesDto from(ResourceRequirements resources) {
			return new ResourcesDto(resources.cpu(), resources.ramMib(), resources.vramMib(), resources.environments());
		}

	}

	record SpecDto(
			@NotBlank @Size(max = 200) String profile,
			List<@NotNull String> command,
			@Valid ResourcesDto resources,
			@Positive Integer timeoutSeconds,
			List<@NotBlank String> inputs,
			List<@NotBlank String> outputs) {

		StepSpec toDomain() {
			return new StepSpec(profile, command, resources == null ? null : resources.toDomain(),
					Objects.requireNonNullElse(timeoutSeconds, DEFAULT_TIMEOUT_SECONDS), inputs, outputs);
		}

		static SpecDto from(StepSpec spec) {
			return new SpecDto(spec.profile(), spec.command(), ResourcesDto.from(spec.resources()),
					spec.timeoutSeconds(), spec.inputs(), spec.outputs());
		}

	}

	record StepRequest(
			@Positive int seq,
			@NotNull StepKind kind,
			@Pattern(regexp = Identifiers.NAME_PATTERN) String machine,
			Set<@NotNull Integer> requires,
			@NotNull @Valid SpecDto spec) {

		StepDraft toDomain() {
			return new StepDraft(seq, kind, machine, requires, spec.toDomain());
		}

	}

	record CreateRunRequest(
			@NotNull @Pattern(regexp = Identifiers.NAME_PATTERN) String projectId,
			@NotNull @Pattern(regexp = Identifiers.NAME_PATTERN) String snapshotId,
			@NotNull UUID requestKey,
			@NotBlank @Size(max = 2000) String goal,
			@NotNull ResultMode resultMode,
			@NotEmpty List<@NotNull @Valid StepRequest> steps,
			PolicyType policy) {

		CreateRunCommand toCommand() {
			return new CreateRunCommand(projectId, snapshotId, requestKey, goal, resultMode,
					steps.stream().map(StepRequest::toDomain).toList(), policy);
		}

	}

	/** One try. {@code connectionLost} means silent, not stopped. */
	record AttemptResponse(int no, String machine, AttemptState state, boolean connectionLost, Instant startedAt,
			Instant lastSeenUntil, Instant endedAt, Integer exitCode, String detail) {

		static AttemptResponse from(Attempt attempt, StepStatus stepStatus) {
			return new AttemptResponse(attempt.getNo(), attempt.getMachine(), attempt.getState(),
					attempt.isActive() && stepStatus == StepStatus.CONNECTION_LOST, attempt.getStartedAt(),
					attempt.getLeaseUntil(), attempt.getEndedAt(), attempt.getExitCode(), attempt.getDetail());
		}

	}

	record StepResponse(int seq, StepKind kind, String machine, StepStatus status, Integer stepsAhead,
			Set<Integer> requires, SpecDto spec, List<AttemptResponse> attempts) {

		static StepResponse from(Step step, RunDetails details) {
			StepStatus status = details.progress().stepStatus(step.getSeq());
			return new StepResponse(step.getSeq(), step.getKind(), step.getMachine(), status,
					details.stepsAhead().get(step.getSeq()), step.getRequires(), SpecDto.from(step.getSpec()),
					details.attempts().stream().filter(attempt -> attempt.getSeq() == step.getSeq())
							.map(attempt -> AttemptResponse.from(attempt, status)).toList());
		}

	}

	/** Download the bytes from {@code /objects/{sha}/content}. */
	record ResultResponse(int seq, int attempt, String name, ResultKind kind, String sha) {

		static ResultResponse from(Result result) {
			return new ResultResponse(result.getId().getSeq(), result.getId().getNo(), result.getName(), result.getKind(),
					result.getSha());
		}

	}

	/** Why a step went to its machine; {@code estimateSeconds} is null when there was too little history. */
	record PlacementResponse(int seq, String machine, PolicyType policy, String reason, Long estimateSeconds) {

		static PlacementResponse from(Placement placement) {
			return new PlacementResponse(placement.seq(), placement.machine(), placement.policy(), placement.reason(),
					placement.estimate() == null ? null : placement.estimate().toSeconds());
		}

	}

	/** {@code placements} is filled only in the response that created the run. */
	record RunResponse(UUID id, String projectId, String snapshotId, String goal, ResultMode resultMode,
			RunStatus status, String requestedBy, UUID requestKey, Instant createdAt, String approvedBy,
			Instant approvedAt, String cancelRequestedBy, Instant cancelRequestedAt, boolean safeToDisconnect,
			List<StepResponse> steps, List<ResultResponse> results, List<PlacementResponse> placements) {

		static RunResponse from(RunDetails details) {
			return from(details, List.of());
		}

		static RunResponse from(RunDetails details, List<Placement> placements) {
			Run run = details.run();
			return new RunResponse(run.getId().getId(), run.getSnapshot().getProjectId(), run.getSnapshot().getId(),
					run.getGoal(), run.getResultMode(), details.progress().status(), run.getRequestedBy(),
					run.getRequestKey(), run.getCreatedAt(), run.getApprovedBy(), run.getApprovedAt(),
					run.getCancelRequestedBy(), run.getCancelRequestedAt(), details.safeToDisconnect(),
					details.steps().stream().map(step -> StepResponse.from(step, details)).toList(),
					details.results().stream().map(ResultResponse::from).toList(),
					placements.stream().map(PlacementResponse::from).toList());
		}

	}

	record RunSummary(UUID id, String projectId, String snapshotId, String goal, RunStatus status,
			String requestedBy, Instant createdAt) {

		static RunSummary from(RunOverview overview) {
			Run run = overview.run();
			return new RunSummary(run.getId().getId(), run.getSnapshot().getProjectId(), run.getSnapshot().getId(),
					run.getGoal(), overview.progress().status(), run.getRequestedBy(), run.getCreatedAt());
		}

	}

}
