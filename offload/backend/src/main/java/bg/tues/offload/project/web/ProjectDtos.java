package bg.tues.offload.project.web;

import bg.tues.offload.common.web.Identifiers;
import bg.tues.offload.project.domain.ObjectRef;
import bg.tues.offload.project.domain.Project;
import bg.tues.offload.project.domain.Snapshot;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Request and response bodies of the project, object and snapshot API. */
final class ProjectDtos {

	private ProjectDtos() {
	}

	record CreateProjectRequest(
			@NotNull @Pattern(regexp = Identifiers.NAME_PATTERN) String id,
			@NotBlank @Size(max = 200) String name) {
	}

	record ProjectResponse(String id, String name) {

		static ProjectResponse from(Project project) {
			return new ProjectResponse(project.getProjectId(), project.getName());
		}

	}

	record RegisterObjectRequest(
			@NotNull @Pattern(regexp = Identifiers.SHA256_PATTERN) String sha,
			@PositiveOrZero long byteCount,
			@NotBlank @Size(max = 2000) String locator) {
	}

	record ObjectResponse(String sha, long byteCount, String locator) {

		static ObjectResponse from(ObjectRef object) {
			return new ObjectResponse(object.getSha(), object.getByteCount(), object.getLocator());
		}

	}

	record FileDto(@NotBlank String path, @NotNull @Pattern(regexp = Identifiers.SHA256_PATTERN) String sha) {
	}

	record CreateSnapshotRequest(
			@NotNull @Pattern(regexp = Identifiers.NAME_PATTERN) String id,
			@NotEmpty List<@NotNull @Valid FileDto> files) {

		/** path → sha; the same path twice is a client error, not "last one wins". */
		Map<String, String> filesByPath() {
			Map<String, String> byPath = new LinkedHashMap<>();
			for (FileDto file : files) {
				if (byPath.put(file.path(), file.sha()) != null) {
					throw new IllegalArgumentException("Path '%s' is listed twice".formatted(file.path()));
				}
			}
			return byPath;
		}

	}

	record SnapshotSummary(String id, Instant createdAt, int fileCount) {

		static SnapshotSummary from(Snapshot snapshot) {
			return new SnapshotSummary(snapshot.getId().getId(), snapshot.getCreatedAt(), snapshot.getFiles().size());
		}

	}

	record SnapshotResponse(String projectId, String id, Instant createdAt, List<FileDto> files) {

		static SnapshotResponse from(Snapshot snapshot) {
			List<FileDto> files = snapshot.getFiles().entrySet().stream()
					.map(file -> new FileDto(file.getKey(), file.getValue()))
					.toList();
			return new SnapshotResponse(snapshot.getId().getProjectId(), snapshot.getId().getId(),
					snapshot.getCreatedAt(), files);
		}

	}

}
