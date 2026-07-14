package dev.attilatorok.radar.api.news;

import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URL;
import java.net.URLConnection;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Set;

/**
 * Fetches RSS/Atom feeds and stores new articles incrementally.
 *
 * <h2>Incremental design</h2>
 * <p>Each {@link RssFeedSource} records {@code lastCheckedAt} – the timestamp of
 * the most-recently imported article.  On every poll only items published
 * <em>after</em> that timestamp are written, so re-fetching an already-seen feed
 * is a no-op.  This is safe for backends that are restarted infrequently.</p>
 *
 * <h2>Startup behaviour</h2>
 * <p>{@link #fetchOnStartup()} runs once as soon as the application is ready
 * (via {@link ApplicationReadyEvent}).  A separate {@link #fetchScheduled()}
 * method polls every hour while the process is running.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RssFetchService {

	private static final Set<String> KEY_WORDS = Set.of("állampapír", "ingatlan", "adó", "befektetés", "piac", "csökken", "nő", "erő",
			"gyeng", "hitel", "csok", "babavaro", "otthon");

    private final RssFeedSourceRepository sourceRepo;
    private final RssArticleRepository    articleRepo;

    // ── Default feed sources (seeded into the DB on first startup) ────────────

    private static final List<RssFeedSource> DEFAULT_SOURCES = List.of(
            new RssFeedSource("portfolio_ingatlan",
                    "Portfolio.hu – Ingatlan hírek",
                    "https://www.portfolio.hu/rss/ingatlan.xml"),
            new RssFeedSource("portfolio_gazdasag",
                    "Portfolio.hu – Befektetés hírek",
                    "https://www.portfolio.hu/rss/befektetes.xml"),
            new RssFeedSource("telex_gazdasag",
                    "Telex - Gazdaság",
                    "https://telex.hu/rss/archivum?filters=%7B%22superTagSlugs%22%3A%5B%22gazdasag%22%5D%2C%22parentId%22%3A%5B%22null%22%5D%7D&oldal=1&perPage=100"),
            new RssFeedSource("allampapir",
                    "Állampapír",
                    "https://allampapirkalkulator.hu/rss")
    );

    // ── Lifecycle hooks ───────────────────────────────────────────────────────

    /** Seeds default sources and immediately fetches any missed articles. */
    @EventListener(ApplicationReadyEvent.class)
    public void fetchOnStartup() {
        seedDefaultSources();
        log.info("RSS: startup fetch triggered");
        fetchAll();
    }

    /** Hourly re-fetch while the process is alive (no-op if articles are current). */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1H")
    public void fetchScheduled() {
        log.debug("RSS: scheduled hourly fetch");
        fetchAll();
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /** Returns the most recent 100 articles across all sources. */
    public List<RssArticle> getLatest() {
        return articleRepo.findTop100ByOrderByPublishedAtDescFetchedAtDesc();
    }

    /** Returns all configured sources (enabled and disabled). */
    public List<RssFeedSource> getSources() {
        return sourceRepo.findAll();
    }

    /**
     * Manually triggers a full fetch of all enabled sources.
     * Safe to call concurrently – duplicate-checking is done per-URL.
     */
    @Transactional
    public int fetchAll() {
        List<RssFeedSource> sources = sourceRepo.findByEnabledTrue();
        int total = 0;
        for (RssFeedSource src : sources) {
            try {
                total += fetchSource(src);
            } catch (Exception ex) {
                log.warn("RSS: failed to fetch '{}' ({}): {}", src.getName(), src.getFeedUrl(), ex.getMessage());
            }
        }
        log.info("RSS: {} new article(s) imported across {} source(s)", total, sources.size());
        return total;
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /** Seeds any DEFAULT_SOURCES that are not yet in the DB. */
    private void seedDefaultSources() {
        for (RssFeedSource src : DEFAULT_SOURCES) {
            if (!sourceRepo.existsById(src.getKey())) {
                sourceRepo.save(src);
                log.info("RSS: seeded source '{}'", src.getKey());
            }
        }
    }

    /**
     * Fetches one feed, persists new articles, and updates {@code lastCheckedAt}.
     *
     * @return number of new articles imported
     */
    private int fetchSource(RssFeedSource source) throws Exception {
        LocalDateTime cutoff = source.getLastCheckedAt(); // null = import everything

        URLConnection conn = new URL(source.getFeedUrl()).openConnection();
        conn.setConnectTimeout(8_000);
        conn.setReadTimeout(15_000);
        conn.setRequestProperty("User-Agent", "IngatlanRadar/1.0 (RSS reader)");

        SyndFeed feed;
        try (XmlReader reader = new XmlReader(conn)) {
            feed = new SyndFeedInput().build(reader);
        }

        int count = 0;
        LocalDateTime latestSeen = cutoff;

        for (SyndEntry entry : feed.getEntries()) {
            String url = entry.getLink();
            if (url == null || url.isBlank()) continue;

            LocalDateTime pubDate = toLocalDateTime(
                    entry.getPublishedDate() != null ? entry.getPublishedDate() : entry.getUpdatedDate());

            // Skip articles older than (or equal to) the last-checked cutoff
            if (cutoff != null && pubDate != null && !pubDate.isAfter(cutoff)) continue;

            // Duplicate guard (handles re-runs with null cutoff)
            if (articleRepo.existsBySourceKeyAndUrl(source.getKey(), url)) continue;

            RssArticle article = new RssArticle();
            article.setSourceKey(source.getKey());
            article.setSourceName(source.getName());
            article.setTitle(stripHtml(entry.getTitle()));
            article.setUrl(url);
            article.setDescription(entry.getDescription() != null
                    ? stripHtml(entry.getDescription().getValue()) : null);
            article.setPublishedAt(pubDate);
            article.setFetchedAt(LocalDateTime.now());
            articleRepo.save(article);

            count++;
            if (latestSeen == null || (pubDate != null && pubDate.isAfter(latestSeen))) {
                latestSeen = pubDate;
            }
        }

        // Advance the cursor so next run is incremental
        if (latestSeen != null && (cutoff == null || latestSeen.isAfter(cutoff))) {
            source.setLastCheckedAt(latestSeen);
            sourceRepo.save(source);
        } else if (cutoff == null) {
            // Even if no articles had dates, mark as checked so we don't re-import everything
            source.setLastCheckedAt(LocalDateTime.now());
            sourceRepo.save(source);
        }

        if (count > 0) log.info("RSS: '{}' → {} new article(s)", source.getName(), count);
        return count;
    }

    private static LocalDateTime toLocalDateTime(Date date) {
        if (date == null) return null;
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
    }

    /** Very light HTML tag stripper for titles / descriptions from feed content. */
    private static String stripHtml(String html) {
        if (html == null) return null;
        return html.replaceAll("<[^>]+>", "").replaceAll("&amp;", "&")
                   .replaceAll("&lt;", "<").replaceAll("&gt;", ">")
                   .replaceAll("&nbsp;", " ").replaceAll("\\s{2,}", " ").strip();
    }
}

