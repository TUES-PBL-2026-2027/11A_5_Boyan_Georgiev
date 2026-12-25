package bg.tues.offload;

import bg.tues.offload.worker.Worker;
import java.util.Arrays;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class OffloadBackendApplication {

	/** One program, two roles: the coordinator by default, or a machine's worker. */
	public static void main(String[] args) {
		if (args.length > 0 && args[0].equals("worker")) {
			Worker.main(Arrays.copyOfRange(args, 1, args.length));
			return;
		}
		SpringApplication.run(OffloadBackendApplication.class, args);
	}

}
