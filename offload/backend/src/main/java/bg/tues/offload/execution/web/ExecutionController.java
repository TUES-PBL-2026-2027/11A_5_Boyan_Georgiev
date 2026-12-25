package bg.tues.offload.execution.web;

import bg.tues.offload.common.web.ApiHeaders;
import bg.tues.offload.execution.service.ExecutionService;
import bg.tues.offload.execution.web.ExecutionDtos.AssignmentResponse;
import bg.tues.offload.execution.web.ExecutionDtos.ClaimRequest;
import bg.tues.offload.execution.web.ExecutionDtos.CompleteRequest;
import bg.tues.offload.execution.web.ExecutionDtos.RenewResponse;
import bg.tues.offload.run.domain.AttemptId;
import bg.tues.offload.run.domain.RunId;
import bg.tues.offload.run.domain.StepId;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Used by the worker on each machine, except {@code confirm-stopped}, which is for people. */
@RestController
@RequestMapping("/api/workspaces/{ws}")
class ExecutionController {

	private final ExecutionService service;

	ExecutionController(ExecutionService service) {
		this.service = service;
	}

	/** 200 with the next step, or 204 when there is nothing to do. */
	@PostMapping("/machines/{machine}/claim")
	ResponseEntity<AssignmentResponse> claim(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable String machine, @Valid @RequestBody ClaimRequest request) {
		return service.claim(ws, actor, machine, request.claimKey()).map(AssignmentResponse::from)
				.map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
	}

	@PostMapping("/runs/{runId}/steps/{seq}/attempts/{no}/renew")
	RenewResponse renew(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws, @PathVariable UUID runId,
			@PathVariable int seq, @PathVariable int no, @Valid @RequestBody ClaimRequest request) {
		return new RenewResponse(service.renew(ws, actor, attemptId(ws, runId, seq, no), request.claimKey()));
	}

	@PostMapping("/runs/{runId}/steps/{seq}/attempts/{no}/complete")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void complete(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws, @PathVariable UUID runId,
			@PathVariable int seq, @PathVariable int no, @Valid @RequestBody CompleteRequest request) {
		service.complete(ws, actor, attemptId(ws, runId, seq, no), request.claimKey(), request.toDomain());
	}

	/** A person confirms that the lost machine no longer runs the step; afterwards it can be retried. */
	@PostMapping("/runs/{runId}/steps/{seq}/confirm-stopped")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void confirmStopped(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws, @PathVariable UUID runId,
			@PathVariable int seq) {
		service.confirmStopped(ws, actor, runId, seq);
	}

	private static AttemptId attemptId(Long ws, UUID runId, int seq, int no) {
		return new AttemptId(new StepId(new RunId(ws, runId), seq), no);
	}

}
