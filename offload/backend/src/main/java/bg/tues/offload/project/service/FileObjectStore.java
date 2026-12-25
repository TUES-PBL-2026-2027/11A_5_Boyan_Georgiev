package bg.tues.offload.project.service;

import bg.tues.offload.project.domain.Sha256;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Keeps objects as files: {@code <directory>/<workspace>/<first two hex digits>/<sha>}. */
@Component
public class FileObjectStore implements ObjectStore {

	private final Path root;

	public FileObjectStore(StorageProperties properties) {
		this.root = properties.directory().toAbsolutePath().normalize();
	}

	@Override
	public long store(Long ws, String sha, InputStream content) throws IOException {
		Path target = pathOf(ws, sha);
		Files.createDirectories(target.getParent());
		Path partial = Files.createTempFile(target.getParent(), "upload-", ".part");
		try {
			MessageDigest digest = sha256();
			long bytes;
			try (InputStream hashed = new DigestInputStream(content, digest)) {
				bytes = Files.copy(hashed, partial, StandardCopyOption.REPLACE_EXISTING);
			}
			String actual = HexFormat.of().formatHex(digest.digest());
			if (!actual.equals(sha)) {
				throw new IllegalArgumentException("Content has hash %s, not %s".formatted(actual, sha));
			}
			// Readers see either nothing or the whole, verified file.
			Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			return bytes;
		}
		finally {
			Files.deleteIfExists(partial);
		}
	}

	@Override
	public Optional<Path> find(Long ws, String sha) {
		return Optional.of(pathOf(ws, sha)).filter(Files::isRegularFile);
	}

	/** The hash is validated first, so it can never be used to leave the folder. */
	private Path pathOf(Long ws, String sha) {
		Sha256.require(sha);
		return root.resolve(ws.toString()).resolve(sha.substring(0, 2)).resolve(sha);
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("Every Java runtime has SHA-256", ex);
		}
	}

}
