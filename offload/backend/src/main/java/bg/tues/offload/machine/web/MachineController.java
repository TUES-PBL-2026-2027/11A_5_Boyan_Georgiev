package bg.tues.offload.machine.web;

import bg.tues.offload.common.web.ApiHeaders;
import bg.tues.offload.common.web.Identifiers;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.ResourceRequirements;
import bg.tues.offload.machine.service.MachineService;
import bg.tues.offload.machine.web.MachineDtos.AvailabilityResponse;
import bg.tues.offload.machine.web.MachineDtos.KeyResponse;
import bg.tues.offload.machine.web.MachineDtos.MachineResponse;
import bg.tues.offload.machine.web.MachineDtos.RegisterMachineRequest;
import bg.tues.offload.machine.web.MachineDtos.ResourcesRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST API for the machines of one workspace. {@code X-Actor} names who is acting. */
@RestController
@RequestMapping("/api/workspaces/{ws}/machines")
class MachineController {

	private final MachineService service;

	MachineController(MachineService service) {
		this.service = service;
	}

	@PostMapping
	ResponseEntity<MachineResponse> register(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@Valid @RequestBody RegisterMachineRequest request) {
		Machine machine = service.register(ws, actor, request.name(), request.resources().toDomain());
		return ResponseEntity.created(URI.create("/api/workspaces/%d/machines/%s".formatted(ws, machine.getName())))
				.body(MachineResponse.from(machine));
	}

	@GetMapping
	List<MachineResponse> list(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws) {
		return service.list(ws, actor).stream().map(MachineResponse::from).toList();
	}

	@GetMapping("/{name}")
	MachineResponse get(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws, @PathVariable String name) {
		return MachineResponse.from(service.get(ws, actor, name));
	}

	/** Heartbeat: the machine reports what is free right now. */
	@PutMapping("/{name}/resources")
	MachineResponse reportResources(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable String name, @Valid @RequestBody ResourcesRequest request) {
		return MachineResponse.from(service.reportResources(ws, actor, name, request.toDomain()));
	}

	@PostMapping("/{name}/disable")
	MachineResponse disable(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable String name) {
		return MachineResponse.from(service.disable(ws, actor, name));
	}

	@PostMapping("/{name}/enable")
	MachineResponse enable(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable String name) {
		return MachineResponse.from(service.enable(ws, actor, name));
	}

	/** A new key for this machine, shown only in this answer. The previous key stops working. */
	@PostMapping("/{name}/key")
	ResponseEntity<KeyResponse> issueKey(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable @Pattern(regexp = Identifiers.NAME_PATTERN) String name) {
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new KeyResponse(service.issueKey(ws, actor, name).text()));
	}

	@DeleteMapping("/{name}/key")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeKey(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws, @PathVariable String name) {
		service.removeKey(ws, actor, name);
	}

	/** E.g. {@code ?cpu=2&ramMib=4096&vramMib=8192&env=java21&env=cuda12}. */
	@GetMapping("/{name}/availability")
	AvailabilityResponse availability(@RequestHeader(ApiHeaders.ACTOR) String actor, @PathVariable Long ws,
			@PathVariable String name,
			@RequestParam(defaultValue = "0") BigDecimal cpu,
			@RequestParam(defaultValue = "0") long ramMib,
			@RequestParam(defaultValue = "0") long vramMib,
			@RequestParam(name = "env", required = false) List<String> environments) {
		ResourceRequirements required = new ResourceRequirements(cpu, ramMib, vramMib, environments);
		return AvailabilityResponse.from(service.checkAvailability(ws, actor, name, required));
	}

}
