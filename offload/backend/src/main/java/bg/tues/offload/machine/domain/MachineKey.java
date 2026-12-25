package bg.tues.offload.machine.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The secret with which a machine proves who it is, written as {@code workspace.machine.secret}.
 * The first two parts say where to look, so a worker needs nothing else. The secret has 256 random
 * bits, which nobody can guess, so a plain SHA-256 is enough to store it (unlike a password).
 */
public record MachineKey(long workspace, String machine, String secret) {

	/** A machine name may contain dots, the secret may not, so the last dot is always the border. */
	private static final Pattern FORMAT = Pattern.compile("([0-9]{1,18})\\.([A-Za-z0-9._-]{1,64})\\.([A-Za-z0-9_-]{43})");
	private static final SecureRandom RANDOM = new SecureRandom();

	public static MachineKey create(MachineId id) {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return new MachineKey(id.getWs(), id.getName(), Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
	}

	public static MachineKey parse(String text) {
		Matcher parts = FORMAT.matcher(text == null ? "" : text.strip());
		if (!parts.matches()) {
			throw new IllegalArgumentException("This is not a machine key"); // never repeat a secret in a message
		}
		return new MachineKey(Long.parseLong(parts.group(1)), parts.group(2), parts.group(3));
	}

	public String hash() {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text().getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex); // every Java has SHA-256
		}
	}

	/** The form given to the machine. Shown once and never stored by the coordinator. */
	public String text() {
		return "%d.%s.%s".formatted(workspace, machine, secret);
	}

	/** Hides the secret, so the key cannot end up in a log by accident. */
	@Override
	public String toString() {
		return "%d.%s.***".formatted(workspace, machine);
	}

}
