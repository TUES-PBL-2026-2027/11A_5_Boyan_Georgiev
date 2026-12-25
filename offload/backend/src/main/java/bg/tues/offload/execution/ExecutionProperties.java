package bg.tues.offload.execution;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code offload.execution.*}: how long a running step may stay silent. */
@ConfigurationProperties("offload.execution")
public record ExecutionProperties(@DefaultValue("60s") Duration lease) {
}
