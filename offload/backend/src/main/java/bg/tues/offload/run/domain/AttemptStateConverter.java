package bg.tues.offload.run.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
class AttemptStateConverter implements AttributeConverter<AttemptState, String> {

	@Override
	public String convertToDatabaseColumn(AttemptState item) {
		return item == null ? null : item.dbValue();
	}

	@Override
	public AttemptState convertToEntityAttribute(String value) {
		return value == null ? null : AttemptState.fromDbValue(value);
	}

}
