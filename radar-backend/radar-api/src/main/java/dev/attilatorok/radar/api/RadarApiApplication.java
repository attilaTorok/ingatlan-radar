package dev.attilatorok.radar.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Runnable Spring Boot application.
 *
 * <p>Component scanning and JPA scanning are broadened to cover all
 * {@code dev.attilatorok.radar.*} sub-packages that live in the domain modules (radar-property, radar-finance, radar-savings, radar-loan).
 */
@SpringBootApplication(scanBasePackages = "dev.attilatorok.radar")
@EntityScan(basePackages = "dev.attilatorok.radar")
@EnableJpaRepositories(basePackages = "dev.attilatorok.radar")
public class RadarApiApplication {

	static void main(String[] args) {
		SpringApplication.run(RadarApiApplication.class, args);
	}

}
