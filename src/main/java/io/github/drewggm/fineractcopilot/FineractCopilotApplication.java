package io.github.drewggm.fineractcopilot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FineractCopilotApplication {

	public static void main(String[] args) {
		SpringApplication.run(FineractCopilotApplication.class, args);
	}

}
