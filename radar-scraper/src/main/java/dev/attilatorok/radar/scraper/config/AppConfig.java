package dev.attilatorok.radar.scraper.config;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Loads scraper configuration from a {@code scraper.properties} file.
 *
 * <p>Resolution order:
 * <ol>
 *   <li>A {@code scraper.properties} file in the current working directory
 *       (i.e. the folder where the jar is located when run by Windows Scheduler).</li>
 *   <li>The {@code scraper.properties} bundled inside the jar as a classpath default.</li>
 * </ol>
 */
@Slf4j
public class AppConfig {

    private static final String CONFIG_FILE = "scraper.properties";

    private final Properties props;

    public AppConfig() {
        this.props = load();
    }

    // -------------------------------------------------------------------------

    private Properties load() {
        Properties p = new Properties();

        // 1. External override next to the jar
        Path external = Path.of(CONFIG_FILE);
        if (Files.exists(external)) {
            try (InputStream in = Files.newInputStream(external)) {
                p.load(in);
                log.info("Config loaded from: {}", external.toAbsolutePath());
                return p;
            } catch (IOException e) {
                log.warn("Could not read external '{}', falling back to classpath defaults.", external, e);
            }
        }

        // 2. Classpath default (packaged inside the jar)
        try (InputStream in = AppConfig.class.getClassLoader().getResourceAsStream(CONFIG_FILE)) {
            if (in != null) {
                p.load(in);
                log.info("Config loaded from classpath defaults.");
            } else {
                log.warn("No '{}' found on classpath – running with hardcoded defaults.", CONFIG_FILE);
            }
        } catch (IOException e) {
            log.warn("Error reading classpath config.", e);
        }

        return p;
    }

    // -------------------------------------------------------------------------
    // Typed accessors with safe defaults
    // -------------------------------------------------------------------------

    public String getDbUrl() {
        return props.getProperty("db.url",
                "jdbc:h2:file:~/ingatlandb;AUTO_SERVER=TRUE;MODE=REGULAR");
    }

    public String getDbUser() {
        return props.getProperty("db.user", "sa");
    }

    public String getDbPassword() {
        return props.getProperty("db.password", "");
    }

    public String getFilterUrl() {
        return props.getProperty("filter.url", "");
    }

    public int getMaxPages() {
        try {
            return Integer.parseInt(props.getProperty("scraper.max.pages", "50").trim());
        } catch (NumberFormatException e) {
            log.warn("Invalid value for 'scraper.max.pages', defaulting to 50.");
            return 50;
        }
    }
}

