package bg.tues.offload.run.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
class StepKindConverter implements AttributeConverter<StepKind, String> {

	@Override
	public String convertToDatabaseColumn(StepKind kind) {
		return kind == null ? null : kind.dbValue();
	}

	@Override
	public StepKind convertToEntityAttribute(String value) {
		return value == null ? null : StepKind.fromDbValue(value);
	}

}
