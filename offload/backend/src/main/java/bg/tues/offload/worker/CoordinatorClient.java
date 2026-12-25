package bg.tues.offload.worker;

import bg.tues.offload.common.web.ApiHeaders;
import bg.tues.offload.execution.web.ExecutionDtos.AssignmentResponse;
import bg.tues.offload.execution.web.ExecutionDtos.ClaimRequest;
import bg.tues.offload.execution.web.ExecutionDtos.CompleteRequest;
import bg.tues.offload.execution.web.ExecutionDtos.RenewResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The worker's side of the HTTP API. It makes one important difference:
 * {@link UnreachableException} means "no answer, try again later", {@link RefusedException}
 * means "the answer is no".
 */
class CoordinatorClient {

	/** No usable answer: no network, a time limit, or an error inside the coordinator. */
	static class UnreachableException extends Exception {

		UnreachableException(String message) {
			super(message);
		}

	}

	/** The coordinator understood the request and refused it (4xx). Repeating it will not help. */
	static class RefusedException extends RuntimeException {

		private final int status;

		RefusedException(int status, String message) {
			super(message);
			this.status = status;
		}

		int status() {
			return status;
		}

	}

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private final JsonMapper json = JsonMapper.builder().build();
	private final WorkerConfig config;

	CoordinatorClient(WorkerConfig config) {
		this.config = config;
	}

	/** Heartbeat. The first one also registers the machine. */
	void report(ResourceProbe.Resources resources) throws UnreachableException, InterruptedException {
		try {
			send("PUT", "/machines/%s/resources".formatted(config.name()), resources);
		}
		catch (RefusedException ex) {
			if (ex.status() != 404 || config.key() != null) { // a machine with a key is already registered
				throw ex;
			}
			send("POST", "/machines", Map.of("name", config.name(), "resources", resources));
		}
	}

	Optional<AssignmentResponse> claim(UUID claimKey) throws UnreachableException, InterruptedException {
		HttpResponse<String> response = send("POST", "/machines/%s/claim".formatted(config.name()), new ClaimRequest(claimKey));
		return response.statusCode() == 204 ? Optional.empty()
				: Optional.of(json.readValue(response.body(), AssignmentResponse.class));
	}

	/** Returns whether the run was cancelled. */
	boolean renew(ClaimState.Work work, UUID claimKey) throws UnreachableException, InterruptedException {
		return json.readValue(send("POST", pathOf(work) + "/renew", new ClaimRequest(claimKey)).body(), RenewResponse.class)
				.cancelRequested();
	}

	void complete(ClaimState.Work work, CompleteRequest report) throws UnreachableException, InterruptedException {
		send("POST", pathOf(work) + "/complete", report);
	}

	List<String> missing(List<String> shas) throws UnreachableException, InterruptedException {
		return json.readValue(send("POST", "/objects/missing", shas).body(), new TypeReference<List<String>>() {
		});
	}

	void upload(String sha, Path file) throws IOException, UnreachableException, InterruptedException {
		HttpRequest request = request("/objects/%s/content".formatted(sha)).timeout(Duration.ofHours(1))
				.header("Content-Type", "application/octet-stream").PUT(BodyPublishers.ofFile(file)).build();
		exchange(request, BodyHandlers.ofString());
	}

	void download(String sha, Path target) throws UnreachableException, InterruptedException {
		HttpRequest request = request("/objects/%s/content".formatted(sha)).timeout(Duration.ofHours(1)).GET().build();
		exchange(request, BodyHandlers.ofFile(target));
	}

	private HttpResponse<String> send(String method, String path, Object body) throws UnreachableException, InterruptedException {
		HttpRequest request = request(path).timeout(Duration.ofSeconds(30)).header("Content-Type", "application/json")
				.method(method, BodyPublishers.ofString(json.writeValueAsString(body))).build();
		return exchange(request, BodyHandlers.ofString());
	}

	private HttpRequest.Builder request(String path) {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("%s/api/workspaces/%d%s".formatted(
				config.server().toString().replaceAll("/+$", ""), config.workspace(), path)));
		return config.key() == null ? request.header(ApiHeaders.ACTOR, config.actor())
				: request.header("Authorization", "Bearer " + config.key().text());
	}

	private <T> HttpResponse<T> exchange(HttpRequest request, HttpResponse.BodyHandler<T> handler)
			throws UnreachableException, InterruptedException {
		HttpResponse<T> response;
		try {
			response = http.send(request, handler);
		}
		catch (IOException ex) {
			throw new UnreachableException(ex.toString());
		}
		int status = response.statusCode();
		if (status >= 500) {
			throw new UnreachableException("Coordinator error " + status);
		}
		if (status >= 400) {
			throw new RefusedException(status, "%d for %s: %s".formatted(status, request.uri().getPath(), response.body()));
		}
		return response;
	}

	private static String pathOf(ClaimState.Work work) {
		return "/runs/%s/steps/%d/attempts/%d".formatted(work.runId(), work.seq(), work.attempt());
	}

}
