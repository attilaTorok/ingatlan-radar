package dev.attilatorok.radar.scraper.config;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;

/**
 * Loads scraper configuration from a {@code scraper.properties} file.
 *
 * <p>Resolution order:
 * <ol>
 *   <li>The file given by the {@code -Dscraper.config=<path>} system property
 *       (used when the backend launches the scraper).</li>
 *   <li>A {@code scraper.properties} file in the current working directory
 *       (i.e. the folder where the jar is located).</li>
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

        // 1. Explicit path, then external override next to the jar
        String explicit = System.getProperty("scraper.config", "").trim();
        Path external = explicit.isEmpty() ? Path.of(CONFIG_FILE) : Path.of(explicit);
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

    /**
     * Whether to run the browser in headless mode.
     * Default is {@code false} (visible window) so the user can intervene when
     * ingatlan.com shows a cookie/CAPTCHA challenge.
     * Set {@code scraper.headless=true} in scraper.properties for fully automated runs.
     */
    public boolean isHeadless() {
        return Boolean.parseBoolean(props.getProperty("scraper.headless", "false"));
    }

    /**
     * Playwright browser channel – {@code chrome} (installed Google Chrome, default),
     * {@code msedge}, or empty for Playwright's bundled Chromium.
     */
    public String getBrowserChannel() {
        return props.getProperty("scraper.browser.channel", "chrome").trim();
    }

    /** Browser profile folder, kept between runs so cookies (consent, Cloudflare) survive. */
    public Path getBrowserProfileDir() {
        String dir = props.getProperty("scraper.browser.profile-dir", "").trim();
        return dir.isEmpty()
                ? Path.of(System.getProperty("user.home"), ".ingatlan-radar-browser")
                : Path.of(dir.replace("~", System.getProperty("user.home")));
    }

    /**
     * If set (e.g. {@code http://localhost:9222}), attach to an already running Chrome
     * started with {@code --remote-debugging-port} instead of launching one.
     */
    public String getCdpUrl() {
        return props.getProperty("scraper.browser.cdp-url", "").trim();
    }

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

    /**
     * Returns one URL per settlement by combining {@code filter.base.url} with each
     * entry in the {@code filter.telepulesek} comma-separated list.
     *
     * <p>This is the recommended mode: one settlement per request → always fits on
     * page 1 → no pagination → no bot-detection.
     *
     * <p>Example {@code scraper.properties}:
     * <pre>
     * filter.base.url=https://ingatlan.com/lista/elado+haz+...+
     * filter.telepulesek=debrecen,hajduboszormeny,teglas
     * </pre>
     */
    public List<String> getFilterUrls() {
        String baseUrl     = props.getProperty("filter.base.url", "").trim();
        String telepulesek = props.getProperty("filter.telepulesek", "").trim();

        if (!baseUrl.isEmpty() && !telepulesek.isEmpty()) {
            List<String> urls = Arrays.stream(telepulesek.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(t -> baseUrl + t)
                    .collect(Collectors.toList());
            if (!urls.isEmpty()) {
                log.info("Using per-settlement mode: {} settlement(s) from 'filter.telepulesek'.", urls.size());
                return urls;
            }
        }

        // Legacy fallback: explicit pipe-separated URLs
        String multi = props.getProperty("filter.urls", "").trim();
        if (!multi.isEmpty()) {
            List<String> urls = Arrays.stream(multi.split("\\|"))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .collect(Collectors.toList());
            if (!urls.isEmpty()) {
                log.info("Using {} filter URL(s) from 'filter.urls'.", urls.size());
                return urls;
            }
        }

        // Legacy fallback: single URL
        String single = props.getProperty("filter.url", "").trim();
        if (single.isEmpty()) {
            log.warn("No filter URL configured. Set 'filter.base.url' + 'filter.telepulesek' in scraper.properties.");
            return List.of();
        }
        log.info("Using single filter URL from 'filter.url'.");
        return List.of(single);
    }
}

