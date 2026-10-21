package dev.attilatorok.radar.scrapercontrol;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Reads and updates the scraper's {@code scraper.properties} file.
 *
 * <p>Updates are applied line by line so comments, ordering and untouched lines
 * stay exactly as they were.  The file is handled as ISO-8859-1 (the encoding
 * {@link Properties#load(java.io.InputStream)} uses), which keeps every byte of
 * untouched lines intact; changed values are written with {@code \\uXXXX} escapes
 * for non-ASCII characters.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScraperConfigService {

    /** One property, with the comment block directly above it as description. */
    public record ConfigEntry(String key, String value, String description) {}

    private final ScraperPaths paths;

    public Path getConfigFile() {
        return paths.getConfigFile();
    }

    public synchronized List<ConfigEntry> read() {
        List<String> lines = readLines();
        Properties values = parse(lines);

        List<ConfigEntry> entries = new ArrayList<>();
        List<String> comment = new ArrayList<>();
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty()) {
                comment.clear();
            } else if (t.startsWith("#") || t.startsWith("!")) {
                String text = utf8(t.substring(1).trim());
                if (!text.matches("[=\\-\\s]*")) comment.add(text);
            } else {
                String key = keyOf(t);
                entries.add(new ConfigEntry(key, values.getProperty(key, ""), String.join("\n", comment)));
                comment.clear();
            }
        }
        return entries;
    }

    /** Replaces the given keys' values; keys not yet in the file are appended. */
    public synchronized List<ConfigEntry> update(Map<String, String> changes) {
        List<String> lines = new ArrayList<>(readLines());
        Set<String> pending = new LinkedHashSet<>(changes.keySet());

        for (int i = 0; i < lines.size(); i++) {
            String t = lines.get(i).trim();
            if (t.isEmpty() || t.startsWith("#") || t.startsWith("!")) continue;
            String key = keyOf(t);
            if (pending.remove(key)) lines.set(i, key + "=" + escape(changes.get(key)));
        }
        for (String key : pending) {
            lines.add(key + "=" + escape(changes.get(key)));
        }

        try {
            Files.write(paths.getConfigFile(), lines, StandardCharsets.ISO_8859_1);
        } catch (IOException e) {
            throw new IllegalStateException("Could not write " + paths.getConfigFile() + ": " + e.getMessage(), e);
        }
        log.info("Scraper config updated ({} key(s)): {}", changes.size(), paths.getConfigFile());
        return read();
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private List<String> readLines() {
        Path file = paths.getConfigFile();
        if (!Files.exists(file)) {
            throw new IllegalArgumentException("Scraper config not found: " + file);
        }
        try {
            return Files.readAllLines(file, StandardCharsets.ISO_8859_1);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + file + ": " + e.getMessage(), e);
        }
    }

    private static Properties parse(List<String> lines) {
        Properties p = new Properties();
        try {
            p.load(new StringReader(String.join("\n", lines)));
        } catch (IOException e) {
            throw new IllegalStateException("Invalid properties file: " + e.getMessage(), e);
        }
        return p;
    }

    private static String keyOf(String trimmedLine) {
        int idx = -1;
        for (int i = 0; i < trimmedLine.length(); i++) {
            char c = trimmedLine.charAt(i);
            if (c == '=' || c == ':') { idx = i; break; }
        }
        return (idx < 0 ? trimmedLine : trimmedLine.substring(0, idx)).trim();
    }

    private static String escape(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder();
        for (char c : value.replace("\r", "").replace("\n", " ").trim().toCharArray()) {
            if (c == '\\') sb.append("\\\\");
            else if (c > 0x7E) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.toString();
    }

    /** Comment lines are usually UTF-8 written into a Latin-1 read file – decode them back. */
    private static String utf8(String latin1) {
        return new String(latin1.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
    }
}
