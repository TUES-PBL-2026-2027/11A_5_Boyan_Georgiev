package bg.tues.offload.scheduling.domain;

/** The available strategies for choosing a machine for a step. */
public enum PolicyType {

	/** The user named the machine; OffLoad only checks that it can take the step. */
	MANUAL,
	/** The free machine with the most headroom and the fewest steps of this plan. */
	RESOURCE_BASED,
	/** The machine expected to finish first, based on earlier runs of the same profile. */
	ESTIMATED_TIME;

	public boolean isAutomatic() {
		return this != MANUAL;
	}

}
