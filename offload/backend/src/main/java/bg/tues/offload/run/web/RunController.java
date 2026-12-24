package bg.tues.offload.run.web;

import bg.tues.offload.common.web.ApiHeaders;
import bg.tues.offload.run.service.RunCreation;
import bg.tues.offload.run.service.RunService;
import bg.tues.offload.run.web.RunDtos.CreateRunRequest;
import bg.tues.offload.run.web.RunDtos.RunResponse;
import bg.tues.offload.run.web.RunDtos.RunSummary;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST API for runs: propose, approve, read. */
@RestController
@RequestMapping("/api/workspaces/{ws}/runs")
class RunController {

	private final RunService service;

	RunController(RunService service) {
		this.service = service;
	}

	/** 201 for a new run, 200 when the same request key and content were sent before (safe retry). */
	@PostMapping
	ResponseEntity<RunResponse> create(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@Valid @RequestBody CreateRunRequest request) {
		RunCreation creation = service.createRun(ws, actor, request.toCommand());
		RunResponse body = RunResponse.from(creation.details(), creation.placements());
		if (!creation.created()) {
			return ResponseEntity.ok(body);
		}
		return ResponseEntity.created(URI.create("/api/workspaces/%d/runs/%s".formatted(ws, body.id()))).body(body);
	}

	@GetMapping
	List<RunSummary> list(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws) {
		return service.listRuns(ws, actor).stream().map(RunSummary::from).toList();
	}

	@GetMapping("/{runId}")
	RunResponse get(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws, @PathVariable UUID runId) {
		return RunResponse.from(service.getRun(ws, actor, runId));
	}

	@PostMapping("/{runId}/approve")
	RunResponse approve(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable UUID runId) {
		return RunResponse.from(service.approveRun(ws, actor, runId));
	}

}
