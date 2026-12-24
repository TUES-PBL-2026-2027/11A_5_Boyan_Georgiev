package bg.tues.offload.project.service;

import bg.tues.offload.project.domain.ObjectRef;

/** Result of registering an object: {@code created} is false when it was already known. */
public record ObjectRegistration(ObjectRef object, boolean created) {
}
