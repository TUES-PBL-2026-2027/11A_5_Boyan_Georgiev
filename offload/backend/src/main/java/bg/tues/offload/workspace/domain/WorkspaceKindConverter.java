package bg.tues.offload.workspace.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Stores {@link WorkspaceKind} as the lowercase text the schema expects ("personal", "enterprise"). */
@Converter(autoApply = true)
class WorkspaceKindConverter implements AttributeConverter<WorkspaceKind, String> {

	@Override
	public String convertToDatabaseColumn(WorkspaceKind kind) {
		return kind == null ? null : kind.dbValue();
	}

	@Override
	public WorkspaceKind convertToEntityAttribute(String value) {
		return value == null ? null : WorkspaceKind.fromDbValue(value);
	}

}
