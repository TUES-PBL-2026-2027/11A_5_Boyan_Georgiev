package bg.tues.offload.project.web;

import bg.tues.offload.common.web.ApiHeaders;
import bg.tues.offload.project.service.ObjectRegistration;
import bg.tues.offload.project.service.ProjectService;
import bg.tues.offload.project.web.ProjectDtos.ObjectResponse;
import bg.tues.offload.project.web.ProjectDtos.RegisterObjectRequest;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Registers file contents by hash. The bytes themselves are not uploaded through this API. */
@RestController
@RequestMapping("/api/workspaces/{ws}/objects")
class ObjectController {

	private final ProjectService service;

	ObjectController(ProjectService service) {
		this.service = service;
	}

	/** 201 for a new object, 200 when the same object was already registered (safe retry). */
	@PostMapping
	ResponseEntity<ObjectResponse> register(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@Valid @RequestBody RegisterObjectRequest request) {
		ObjectRegistration registration = service.registerObject(ws, actor, request.sha(), request.byteCount(),
				request.locator());
		ObjectResponse body = ObjectResponse.from(registration.object());
		if (!registration.created()) {
			return ResponseEntity.ok(body);
		}
		return ResponseEntity.created(URI.create("/api/workspaces/%d/objects/%s".formatted(ws, body.sha()))).body(body);
	}

	@GetMapping("/{sha}")
	ObjectResponse get(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws, @PathVariable String sha) {
		return ObjectResponse.from(service.getObject(ws, actor, sha));
	}

}
