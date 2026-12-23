package bg.tues.offload.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Services ask this clock for the time instead of calling {@code Instant.now()} directly,
 * so tests can use a fixed clock (e.g. "this machine was last seen 31 seconds ago").
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
