package bg.tues.offload.common.error;

/** 403 Forbidden: the caller is known but their role does not allow the action. */
public class ForbiddenException extends RuntimeException {

	public ForbiddenException(String message) {
		super(message);
	}

}
