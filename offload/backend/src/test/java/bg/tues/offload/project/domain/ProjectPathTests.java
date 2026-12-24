package bg.tues.offload.project.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProjectPathTests {

	@ParameterizedTest
	@ValueSource(strings = { "README.md", "src/main/App.java", ".github/workflows/ci.yml", "data/v1..v2.csv" })
	void acceptsRelativePathsInsideTheProject(String path) {
		assertThat(ProjectPath.requireRelative(path)).isEqualTo(path);
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "/etc/passwd", "../secret", "src/../../x", "src//App.java", "./App.java",
			"src/", "src\\App.java" })
	void rejectsPathsThatCouldLeaveTheRootOrAreAmbiguous(String path) {
		assertThatThrownBy(() -> ProjectPath.requireRelative(path)).isInstanceOf(IllegalArgumentException.class);
	}

}
