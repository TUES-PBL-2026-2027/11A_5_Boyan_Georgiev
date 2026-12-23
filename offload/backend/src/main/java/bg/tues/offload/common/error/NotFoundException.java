package bg.tues.offload.common.error;

/** 404 Not Found: the resource does not exist, or the caller is not allowed to know that it exists. */
public class NotFoundException extends RuntimeException {

	public NotFoundException(String message) {
		super(message);
	}

}
