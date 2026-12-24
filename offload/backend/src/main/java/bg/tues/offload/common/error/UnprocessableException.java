package bg.tues.offload.common.error;

/**
 * 422 Unprocessable Content: the request is well-formed, but its content does not fit
 * together, e.g. a snapshot names unknown objects or a plan has an invalid step graph
 * (engineering.md, error codes).
 */
public class UnprocessableException extends RuntimeException {

	public UnprocessableException(String message) {
		super(message);
	}

}
