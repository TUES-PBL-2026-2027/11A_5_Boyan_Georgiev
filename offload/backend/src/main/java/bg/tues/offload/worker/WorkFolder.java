package bg.tues.offload.worker;

import bg.tues.offload.execution.web.ExecutionDtos.AssignmentResponse;
import bg.tues.offload.execution.web.ExecutionDtos.InputDto;
import bg.tues.offload.project.domain.ProjectPath;
import bg.tues.offload.worker.CoordinatorClient.UnreachableException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.stream.Stream;

/**
 * The files of one attempt: {@code files/} is where the program runs, {@code home/} is its empty
 * home folder. Every attempt gets a new folder. Contents come from a cache by hash and are
 * copied, so a program can change its files without damaging the cache.
 */
class WorkFolder {

	private final Path cache;
	private final Path root;

	WorkFolder(Path data, ClaimState.Work work) {
		this.cache = data.resolve("cache");
		this.root = data.resolve("attempts").resolve("%s-%d-%d".formatted(work.runId(), work.seq(), work.attempt()));
	}

	/** Downloads what is not in the cache yet and lays out the snapshot and the inputs. */
	void prepare(AssignmentResponse assignment, CoordinatorClient coordinator) throws IOException, UnreachableException, InterruptedException {
		delete();
		Files.createDirectories(files());
		Files.createDirectories(home());
		for (var file : assignment.files().entrySet()) {
			place(file.getValue(), file.getKey(), coordinator);
		}
		for (InputDto input : assignment.inputs()) {
			place(input.sha(), "inputs/%d/%s".formatted(input.seq(), input.name()), coordinator);
		}
	}

	private void place(String sha, String relative, CoordinatorClient coordinator) throws IOException, UnreachableException, InterruptedException {
		Path target = inside(relative);
		Path cached = cache.resolve(sha.substring(0, 2)).resolve(sha);
		if (!Files.exists(cached)) {
			Files.createDirectories(cached.getParent());
			Path partial = cached.resolveSibling(sha + ".part");
			coordinator.download(sha, partial);
			if (!hash(partial).equals(sha)) {
				Files.delete(partial);
				throw new IOException("Object %s arrived damaged".formatted(sha));
			}
			Files.move(partial, cached, StandardCopyOption.ATOMIC_MOVE);
		}
		Files.createDirectories(target.getParent());
		Files.copy(cached, target);
	}

	Path files() {
		return root.resolve("files");
	}

	Path home() {
		return root.resolve("home");
	}

	Path log() {
		return root.resolve("log.txt");
	}

	/** Checked again here: never trust the sender. On Windows "C:/x" looks relative but is not. */
	private Path inside(String relative) {
		Path path = files().resolve(ProjectPath.requireRelative(relative)).normalize();
		if (!path.startsWith(files().normalize())) {
			throw new IllegalArgumentException("Path '%s' leaves the working folder".formatted(relative));
		}
		return path;
	}

	/** A promised output, only if it is a real file inside the folder (not a link to somewhere else). */
	Path output(String name) throws IOException {
		Path file = inside(name);
		if (!Files.isRegularFile(file) || !file.toRealPath().startsWith(files().toRealPath())) {
			return null;
		}
		return file;
	}

	void delete() throws IOException {
		if (!Files.exists(root)) {
			return;
		}
		try (Stream<Path> tree = Files.walk(root, new FileVisitOption[0])) { // does not follow links
			tree.sorted(Comparator.reverseOrder()).forEach(path -> {
				try {
					Files.delete(path);
				}
				catch (IOException ex) {
					throw new UncheckedIOException(ex);
				}
			});
		}
		catch (UncheckedIOException ex) {
			throw ex.getCause();
		}
	}

	static String hash(Path file) throws IOException {
		try (InputStream in = new DigestInputStream(Files.newInputStream(file), MessageDigest.getInstance("SHA-256"))) {
			in.transferTo(java.io.OutputStream.nullOutputStream());
			return HexFormat.of().formatHex(((DigestInputStream) in).getMessageDigest().digest());
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("Every Java runtime has SHA-256", ex);
		}
	}

}
