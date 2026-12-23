package bg.tues.offload;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class OffloadBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(OffloadBackendApplication.class, args);
	}

}
