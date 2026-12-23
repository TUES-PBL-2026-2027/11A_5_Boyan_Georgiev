package bg.tues.offload.workspace.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Stores {@link Role} as the lowercase text the schema expects ("owner", "admin", "operator"). */
@Converter(autoApply = true)
class RoleConverter implements AttributeConverter<Role, String> {

	@Override
	public String convertToDatabaseColumn(Role role) {
		return role == null ? null : role.dbValue();
	}

	@Override
	public Role convertToEntityAttribute(String value) {
		return value == null ? null : Role.fromDbValue(value);
	}

}
