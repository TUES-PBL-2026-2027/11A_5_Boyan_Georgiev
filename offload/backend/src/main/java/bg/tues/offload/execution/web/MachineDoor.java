package bg.tues.offload.execution.web;

import bg.tues.offload.common.web.ApiHeaders;
import bg.tues.offload.execution.service.ExecutionService;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.MachineKey;
import bg.tues.offload.machine.service.MachineService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A second port, only for machines that come over a network. offload-link leads there and nowhere
 * else (decision 49). A request needs the key of a machine and may only do what its worker does:
 * report itself, take its own steps and move the files of the step it holds now. Everything that
 * is not listed here is refused, so a new endpoint is closed for machines until somebody opens it.
 *
 * <p>The main port stays for people on the coordinator's own computer.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class MachineDoor extends OncePerRequestFilter {

	private static final String BEARER = "Bearer ";
	/** Matched against the raw address: anything encoded or unusual does not match and is refused. */
	private static final Pattern ADDRESS = Pattern.compile("/api/workspaces/([0-9]+)/(.+)");
	private static final Pattern OWN_STEP = Pattern.compile("runs/[0-9a-f-]{36}/steps/[0-9]+/attempts/[0-9]+/(renew|complete)");
	private static final Pattern CONTENT = Pattern.compile("objects/([0-9a-f]{64})/content");

	private final MachineService machines;
	private final ExecutionService execution;
	private final MachinePort port;

	MachineDoor(MachineService machines, ExecutionService execution, MachinePort port) {
		this.machines = machines;
		this.execution = execution;
		this.port = port;
	}

	/** The port of the socket, which a request cannot pretend, unlike the Host header. */
	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return request.getLocalPort() != port.number();
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Optional<Machine> machine = keyOf(request).flatMap(machines::authenticate);
		if (machine.isEmpty()) {
			refuse(response, HttpStatus.UNAUTHORIZED, "This machine is not connected, or its access was removed");
		}
		else if (!allows(machine.get(), request.getMethod(), request.getRequestURI())) {
			refuse(response, HttpStatus.FORBIDDEN, "A machine may not do this");
		}
		else {
			chain.doFilter(new OnBehalfOf(request, machine.get().getKeyCreatedBy()), response);
		}
	}

	private boolean allows(Machine machine, String method, String uri) {
		Matcher address = ADDRESS.matcher(uri);
		if (!address.matches() || !address.group(1).equals(machine.getWorkspaceId().toString())) {
			return false;
		}
		String path = address.group(2);
		String self = "machines/" + machine.getName();
		Matcher content = CONTENT.matcher(path);
		return switch (method) {
			case "PUT" -> path.equals(self + "/resources")
					|| content.matches() && execution.holdsStep(machine.getWorkspaceId(), machine.getName());
			// Closing or renewing also needs the claim key, which only the machine that took the step has.
			case "POST" -> path.equals(self + "/claim") || OWN_STEP.matcher(path).matches()
					|| path.equals("objects/missing") && execution.holdsStep(machine.getWorkspaceId(), machine.getName());
			case "GET" -> content.matches()
					&& execution.needsObject(machine.getWorkspaceId(), machine.getName(), content.group(1));
			default -> false;
		};
	}

	private static Optional<MachineKey> keyOf(HttpServletRequest request) {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header == null || !header.startsWith(BEARER)) {
			return Optional.empty();
		}
		try {
			return Optional.of(MachineKey.parse(header.substring(BEARER.length())));
		}
		catch (IllegalArgumentException ex) {
			return Optional.empty();
		}
	}

	private static void refuse(HttpServletResponse response, HttpStatus status, String detail) throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.getWriter().write("{\"status\":%d,\"detail\":\"%s\"}".formatted(status.value(), detail));
	}

	/** The services check the person who connected the machine; whatever name the machine sent is ignored. */
	private static final class OnBehalfOf extends HttpServletRequestWrapper {

		private final String actor;

		OnBehalfOf(HttpServletRequest request, String actor) {
			super(request);
			this.actor = actor;
		}

		@Override
		public String getHeader(String name) {
			return ApiHeaders.ACTOR.equalsIgnoreCase(name) ? actor : super.getHeader(name);
		}

		@Override
		public Enumeration<String> getHeaders(String name) {
			return ApiHeaders.ACTOR.equalsIgnoreCase(name) ? Collections.enumeration(Collections.singleton(actor))
					: super.getHeaders(name);
		}

	}

}
