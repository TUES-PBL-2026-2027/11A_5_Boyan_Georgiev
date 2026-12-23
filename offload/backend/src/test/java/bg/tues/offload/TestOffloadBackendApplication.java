package bg.tues.offload;

import org.springframework.boot.SpringApplication;

public class TestOffloadBackendApplication {

	public static void main(String[] args) {
		SpringApplication.from(OffloadBackendApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
