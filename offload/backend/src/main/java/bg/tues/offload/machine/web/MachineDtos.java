package bg.tues.offload.machine.web;

import bg.tues.offload.machine.domain.GpuInfo;
import bg.tues.offload.machine.domain.Machine;
import bg.tues.offload.machine.domain.MachineResources;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Request and response bodies of the machine API. */
final class MachineDtos {

	/** Machine names appear in URLs, so they are limited to safe characters. */
	static final String NAME_PATTERN = "[A-Za-z0-9._-]{1,64}";

	private MachineDtos() {
	}

	record GpuDto(@NotBlank String model, @PositiveOrZero long vramFreeMib) {

		GpuInfo toDomain() {
			return new GpuInfo(model, vramFreeMib);
		}

		static GpuDto from(GpuInfo gpu) {
			return new GpuDto(gpu.model(), gpu.vramFreeMib());
		}

	}

	record ResourcesRequest(
			@NotNull @PositiveOrZero BigDecimal cpuFree,
			@PositiveOrZero long ramFreeMib,
			List<@Valid GpuDto> gpus,
			List<@NotBlank String> environments) {

		MachineResources toDomain() {
			List<GpuInfo> gpuInfos = gpus == null ? List.of() : gpus.stream().map(GpuDto::toDomain).toList();
			return new MachineResources(cpuFree, ramFreeMib, gpuInfos, environments);
		}

	}

	record RegisterMachineRequest(
			@NotNull @Pattern(regexp = NAME_PATTERN) String name,
			@NotNull @Valid ResourcesRequest resources) {
	}

	record MachineResponse(String name, boolean enabled, Instant lastSeen, BigDecimal cpuFree, long ramFreeMib,
			List<GpuDto> gpus, List<String> environments) {

		static MachineResponse from(Machine machine) {
			MachineResources resources = machine.getResources();
			return new MachineResponse(machine.getName(), machine.isEnabled(), machine.getLastSeen(),
					resources.cpuFree(), resources.ramFreeMib(),
					resources.gpus().stream().map(GpuDto::from).toList(), resources.environments());
		}

	}

	record AvailabilityResponse(boolean available, List<String> reasons) {

		static AvailabilityResponse from(List<String> reasons) {
			return new AvailabilityResponse(reasons.isEmpty(), reasons);
		}

	}

}
