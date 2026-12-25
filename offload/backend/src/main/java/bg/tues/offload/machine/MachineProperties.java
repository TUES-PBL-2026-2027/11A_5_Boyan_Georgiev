package bg.tues.offload.machine;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings under {@code offload.machines}.
 *
 * @param staleAfter how long without a heartbeat before a machine is treated as offline and
 *        gets no new work. engineering.md proposes a heartbeat every 10 s and stale after 30 s.
 * @param doorPort the port for machines that come over a network; 0 means any free port
 */
@ConfigurationProperties("offload.machines")
public record MachineProperties(@DefaultValue("30s") Duration staleAfter, @DefaultValue("8082") int doorPort) {
}
