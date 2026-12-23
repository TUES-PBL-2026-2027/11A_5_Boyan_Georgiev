package bg.tues.offload.common.error;

/** 409 Conflict: the request clashes with the current state (duplicate, wrong lifecycle state). */
public class ConflictException extends RuntimeException {

	public ConflictException(String message) {
		super(message);
	}

}
