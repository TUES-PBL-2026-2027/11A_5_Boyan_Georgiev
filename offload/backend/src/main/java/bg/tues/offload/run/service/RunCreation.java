package bg.tues.offload.run.service;

/** Result of {@code createRun}: {@code created} is false when the request was a retry. */
public record RunCreation(RunDetails details, boolean created) {
}
