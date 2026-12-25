package bg.tues.offload.project.service;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code offload.storage.*}: the folder with file contents on the coordinator. */
@ConfigurationProperties("offload.storage")
public record StorageProperties(@DefaultValue("data/objects") Path directory) {
}
