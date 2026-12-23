package bg.tues.offload.machine.domain;

/**
 * One graphics card of a machine and its free video memory. Stored as an element of the
 * {@code machine.gpus} JSON array, which is how VRAM is tracked without a schema change.
 */
public record GpuInfo(String model, long vramFreeMib) {

	public GpuInfo {
		if (model == null || model.isBlank()) {
			throw new IllegalArgumentException("GPU model must not be blank");
		}
		if (vramFreeMib < 0) {
			throw new IllegalArgumentException("Free VRAM must not be negative");
		}
		model = model.strip();
	}

}
