package bg.tues.offload.project.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Where the bytes of objects live. An interface, so the local folder can later become shared
 * storage or another machine without changing the services.
 */
public interface ObjectStore {

	/**
	 * Saves the content only if it really has this hash; a partial or damaged upload leaves nothing.
	 *
	 * @return the number of bytes
	 * @throws IllegalArgumentException if the content has a different hash
	 */
	long store(Long ws, String sha, InputStream content) throws IOException;

	/** The stored file, or empty if only the hash is known. */
	Optional<Path> find(Long ws, String sha);

}
