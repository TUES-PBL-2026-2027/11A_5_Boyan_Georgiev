package bg.tues.offload.run.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
class ResultModeConverter implements AttributeConverter<ResultMode, String> {

	@Override
	public String convertToDatabaseColumn(ResultMode mode) {
		return mode == null ? null : mode.dbValue();
	}

	@Override
	public ResultMode convertToEntityAttribute(String value) {
		return value == null ? null : ResultMode.fromDbValue(value);
	}

}
