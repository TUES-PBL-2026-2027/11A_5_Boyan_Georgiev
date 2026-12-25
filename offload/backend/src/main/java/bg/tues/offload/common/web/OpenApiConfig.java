package bg.tues.offload.common.web;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The documentation itself is generated from the controllers, so it cannot get out of date. */
@Configuration
class OpenApiConfig {

	@Bean
	OpenAPI offloadApi() {
		return new OpenAPI().info(new Info().title("OffLoad API").version("0.1")
				.description("Plan heavy work, approve it and run it on your own machines. "
						+ "Every request names who acts in the X-Actor header (no real authentication yet)."));
	}

}
