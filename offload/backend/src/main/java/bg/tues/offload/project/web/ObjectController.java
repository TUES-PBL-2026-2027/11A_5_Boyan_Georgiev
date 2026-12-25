package bg.tues.offload.project.web;

import bg.tues.offload.common.web.ApiHeaders;
import bg.tues.offload.common.web.Identifiers;
import bg.tues.offload.project.service.ObjectRegistration;
import bg.tues.offload.project.service.ProjectService;
import bg.tues.offload.project.web.ProjectDtos.ObjectResponse;
import bg.tues.offload.project.web.ProjectDtos.RegisterObjectRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** File contents by hash: register what is known, ask what is missing, upload and download bytes. */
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

	/** Body: a list of hashes. Answer: the ones whose content still has to be uploaded. */
	@PostMapping("/missing")
	List<String> missing(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@RequestBody @Size(max = 100_000) List<@NotNull @Pattern(regexp = Identifiers.SHA256_PATTERN) String> shas) {
		return service.findMissingContent(ws, actor, shas);
	}

	/** Streams the raw request body to disk, so large files do not fill the memory. */
	@PutMapping("/{sha}/content")
	ObjectResponse upload(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable String sha, HttpServletRequest request) throws IOException {
		return ObjectResponse.from(service.uploadObject(ws, actor, sha, request.getInputStream()));
	}

	@GetMapping("/{sha}/content")
	ResponseEntity<Resource> download(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable String sha) {
		return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
				.body(new FileSystemResource(service.getObjectContent(ws, actor, sha)));
	}

}
