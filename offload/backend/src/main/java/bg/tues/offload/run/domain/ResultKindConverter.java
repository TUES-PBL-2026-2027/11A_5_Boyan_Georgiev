package bg.tues.offload.run.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
class ResultKindConverter implements AttributeConverter<ResultKind, String> {

	@Override
	public String convertToDatabaseColumn(ResultKind item) {
		return item == null ? null : item.dbValue();
	}

	@Override
	public ResultKind convertToEntityAttribute(String value) {
		return value == null ? null : ResultKind.fromDbValue(value);
	}

}
