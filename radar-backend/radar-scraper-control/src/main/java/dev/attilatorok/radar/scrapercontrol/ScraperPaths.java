package dev.attilatorok.radar.scrapercontrol;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Resolves the scraper-related file locations.
 *
 * <p>Relative paths in {@code scraper.runner.*} are resolved against the repository
 * root, found by walking up from the working directory until a folder containing
 * {@code radar-scraper/pom.xml} is found.  This makes the backend work no matter
 * whether it is started from the repo root, the module folder or an IDE.</p>
 */
@Slf4j
@Getter
@Component
public class ScraperPaths {

    private final Path baseDir;
    private final Path jar;
    private final Path configFile;
    private final Path workDir;

    public ScraperPaths(@Value("${scraper.runner.base-dir:}") String baseDir,
                        @Value("${scraper.runner.jar:radar-scraper/target/radar-scraper-1.0-SNAPSHOT.jar}") String jar,
                        @Value("${scraper.runner.config-file:radar-scraper/src/main/resources/scraper.properties}") String configFile,
                        @Value("${scraper.runner.work-dir:.}") String workDir) {
        this.baseDir    = baseDir.isBlank() ? findRepoRoot() : Path.of(baseDir).toAbsolutePath().normalize();
        this.jar        = resolve(jar);
        this.configFile = resolve(configFile);
        this.workDir    = resolve(workDir);
        log.info("Scraper paths – jar: {}, config: {}, work dir: {}", this.jar, this.configFile, this.workDir);
    }

    private Path resolve(String path) {
        Path p = Path.of(path);
        return (p.isAbsolute() ? p : baseDir.resolve(p)).normalize();
    }

    private static Path findRepoRoot() {
        Path cwd = Path.of("").toAbsolutePath();
        for (Path dir = cwd; dir != null; dir = dir.getParent()) {
            if (Files.exists(dir.resolve("radar-scraper").resolve("pom.xml"))) return dir;
        }
        return cwd;
    }
}
