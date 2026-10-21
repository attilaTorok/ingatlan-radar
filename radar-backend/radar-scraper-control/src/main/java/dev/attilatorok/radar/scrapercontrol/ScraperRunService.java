package dev.attilatorok.radar.scrapercontrol;

import dev.attilatorok.radar.property.service.ScraperStagingImporter;
import dev.attilatorok.radar.property.service.ScraperStagingImporter.SyncResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the radar-scraper jar as a child process and imports its results into the
 * main DB once it exits.
 *
 * <p>The scraper runs in its own JVM because it needs a visible browser window and
 * Swing dialogs, while Spring Boot runs headless.  The backend must therefore run on
 * the desktop (not in Docker) for scraping to work.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScraperRunService implements DisposableBean {

    public enum RunState { IDLE, RUNNING, IMPORTING, FINISHED, FAILED, STOPPED }

    public record RunStatus(RunState state, LocalDateTime startedAt, LocalDateTime finishedAt,
                            Integer exitCode, String message, SyncResult syncResult,
                            int logSize, int logFrom, List<String> log) {}

    private static final int MAX_LOG_LINES = 5_000;

    private final ScraperPaths           paths;
    private final ScraperStagingImporter importer;

    private final List<String> logLines = new ArrayList<>();
    private int           droppedLines;
    private RunState      state = RunState.IDLE;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private Integer       exitCode;
    private String        message;
    private SyncResult    syncResult;
    private Process       process;
    private boolean       stopRequested;

    public synchronized RunStatus start() {
        if (state == RunState.RUNNING || state == RunState.IMPORTING) {
            throw new IllegalStateException("A scraper run is already in progress.");
        }
        if (!Files.exists(paths.getJar())) {
            throw new IllegalStateException("Scraper jar not found: " + paths.getJar()
                    + " – build it with: mvn -pl radar-scraper package");
        }

        String java = ProcessHandle.current().info().command().orElse("java");
        ProcessBuilder pb = new ProcessBuilder(java,
                "-Dscraper.config=" + paths.getConfigFile(),
                "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                "-jar", paths.getJar().toString())
                .directory(paths.getWorkDir().toFile())
                .redirectErrorStream(true);

        logLines.clear();
        droppedLines  = 0;
        startedAt     = LocalDateTime.now();
        finishedAt    = null;
        exitCode      = null;
        message       = null;
        syncResult    = null;
        stopRequested = false;
        try {
            process = pb.start();
            process.getOutputStream().close(); // no console input – the scraper uses dialogs
        } catch (IOException e) {
            state   = RunState.FAILED;
            message = "Could not start scraper: " + e.getMessage();
            log.error(message, e);
            return status(0);
        }
        state = RunState.RUNNING;
        log.info("Scraper started (pid {}).", process.pid());
        Process p = process;
        Thread.ofVirtual().name("scraper-run").start(() -> supervise(p));
        return status(0);
    }

    public synchronized RunStatus stop() {
        if (state != RunState.RUNNING || process == null) {
            throw new IllegalStateException("No scraper run is in progress.");
        }
        stopRequested = true;
        process.descendants().forEach(ProcessHandle::destroy);
        process.destroy();
        appendLog("[radar] Stop requested – terminating scraper.");
        return status(0);
    }

    /** Imports pending staging data without running the scraper. */
    public SyncResult importNow() {
        synchronized (this) {
            if (state == RunState.RUNNING || state == RunState.IMPORTING) {
                throw new IllegalStateException("A scraper run is in progress – the import runs automatically afterwards.");
            }
        }
        return importer.sync();
    }

    /** Current status plus log lines starting at {@code since} (absolute line number). */
    public synchronized RunStatus status(int since) {
        int size = droppedLines + logLines.size();
        int from = Math.max(since, droppedLines);
        List<String> tail = from >= size ? List.of() : List.copyOf(logLines.subList(from - droppedLines, logLines.size()));
        return new RunStatus(state, startedAt, finishedAt, exitCode, message, syncResult, size, from, tail);
    }

    // ── Internals ────────────────────────────────────────────────────────────

    private void supervise(Process p) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) appendLog(line);
        } catch (IOException e) {
            appendLog("[radar] Lost scraper output: " + e.getMessage());
        }

        int code;
        try {
            code = p.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            code = -1;
        }
        synchronized (this) {
            exitCode = code;
            state    = RunState.IMPORTING;
        }
        appendLog("[radar] Scraper exited with code " + code + " – importing results…");

        SyncResult result = null;
        String error = null;
        try {
            result = importer.sync();
            appendLog("[radar] Import done: %d new listing(s), %d price event(s), %d possibly-removed flag(s) synced."
                    .formatted(result.listings(), result.priceEvents(), result.removedFlags()));
        } catch (RuntimeException e) {
            error = e.getMessage();
            appendLog("[radar] Import failed: " + error);
        }

        synchronized (this) {
            syncResult = result;
            finishedAt = LocalDateTime.now();
            if (stopRequested) {
                state = RunState.STOPPED;
                message = "Stopped by user.";
            } else if (code != 0 || error != null) {
                state = RunState.FAILED;
                message = error != null ? error : "Scraper exited with code " + code + ".";
            } else {
                state = RunState.FINISHED;
            }
            process = null;
        }
        log.info("Scraper run ended: {} (exit code {}).", state, code);
    }

    private synchronized void appendLog(String line) {
        logLines.add(line);
        if (logLines.size() > MAX_LOG_LINES) {
            logLines.remove(0);
            droppedLines++;
        }
    }

    @Override
    public void destroy() {
        Process p = process;
        if (p != null && p.isAlive()) {
            p.descendants().forEach(ProcessHandle::destroy);
            p.destroy();
        }
    }
}
