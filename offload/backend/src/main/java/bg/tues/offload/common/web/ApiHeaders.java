package bg.tues.offload.common.web;

/** HTTP headers shared by all controllers. */
public final class ApiHeaders {

	/**
	 * Names who performs the request. A deliberate Phase 2 simplification until real
	 * authentication exists; services still check the actor's role in the workspace.
	 */
	public static final String ACTOR = "X-Actor";

	private ApiHeaders() {
	}

}
