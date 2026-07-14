package dev.attilatorok.radar.api.news;

import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URLConnection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Fetches news from RSS/Atom feeds and custom HTML news pages,
 * then stores new articles incrementally.
 *
 * <h2>Source types</h2>
 * <ul>
 *   <li>{@link FetchType#RSS} – standard RSS / Atom, parsed with Rome.
 *       Articles are filtered by {@link RssFeedSource#getKeywords()} when set.</li>
 *   <li>{@link FetchType#HTML} – custom HTML page (e.g. allampapirkalkulator.hu/hirek),
 *       parsed with Jsoup. All articles are accepted (no keyword filter).</li>
 * </ul>
 *
 * <h2>Incremental design</h2>
 * <p>Each {@link RssFeedSource} records {@code lastCheckedAt}.  On every poll only
 * items published <em>after</em> that timestamp are processed; URL-level deduplication
 * guards against double-imports in edge cases.</p>
 *
 * <h2>Keyword filtering (RSS only)</h2>
 * <p>When a source has a non-null {@code keywords} string (comma-separated list),
 * only articles whose title <em>or</em> plain-text description contains at least one
 * keyword (case-insensitive, substring match) are persisted.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RssFetchService {

    private final RssFeedSourceRepository sourceRepo;
    private final RssArticleRepository    articleRepo;

    // ── Default feed sources ──────────────────────────────────────────────────
    //
    // Keywords use substring matching (lower-cased), so "inflác" matches
    // "infláció", "inflációs" etc.  null keywords = accept every article.

    private static final List<RssFeedSource> DEFAULT_SOURCES = List.of(

        new RssFeedSource("portfolio_ingatlan",
            "Portfolio.hu – Ingatlan hírek",
            "https://www.portfolio.hu/rss/ingatlan.xml",
            FetchType.RSS,
            "ingatlan,lakás,lakáspiac,lakásár,ingatlanár,jelzálog,hitel,csok,otthonstart,albérlet,bérleti"),

        new RssFeedSource("portfolio_gazdasag",
            "Portfolio.hu – Befektetés hírek",
            "https://www.portfolio.hu/rss/befektetes.xml",
            FetchType.RSS,
            "állampapír,map,pmáp,bmáp,fixmáp,demmáp,befektetés,kamat,megtakarítás,etf,hozam,tbsz,kötvény,inflác,alapkamat"),

        new RssFeedSource("mno_ingatlan",
            "Magyar Nemzet – Ingatlan",
            "https://magyarnemzet.hu/feed/",
            FetchType.RSS,
            null),   // no keyword filter – feed already scoped to ingatlan

        new RssFeedSource("telex_gazdasag",
            "Telex – Gazdaság",
            "https://telex.hu/rss/gazdasag",
            FetchType.RSS,
            "ingatlan,lakás,lakáspiac,lakásár,állampapír,map,befektetés,kamat,megtakarítás,hitel,jelzálog,infláció,forint"),

        new RssFeedSource("allampapir_kalkulator",
            "Magyar Állampapír Kalkulátor",
            "https://allampapirkalkulator.hu/hirek",
            FetchType.HTML,
            null)    // include every article – site is already fully on-topic
    );

    // ── Lifecycle hooks ───────────────────────────────────────────────────────

    @EventListener(ApplicationReadyEvent.class)
    public void fetchOnStartup() {
        seedDefaultSources();
        log.info("RSS: startup fetch triggered");
        fetchAll();
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1H")
    public void fetchScheduled() {
        log.debug("RSS: scheduled hourly fetch");
        fetchAll();
    }

    // ── Public API ────────────────────────────────────────────────────────────

    public List<RssArticle> getLatest() {
        return articleRepo.findTop100ByOrderByPublishedAtDescFetchedAtDesc();
    }

    public List<RssFeedSource> getSources() {
        return sourceRepo.findAll();
    }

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

    /**
     * Upserts every entry in {@link #DEFAULT_SOURCES} so that URL, name, keywords
     * and fetchType stay in sync with the code even after the initial seed.
     * Also disables the legacy {@code index_gazdasag} source if it still exists.
     */
    private void seedDefaultSources() {
        for (RssFeedSource src : DEFAULT_SOURCES) {
            sourceRepo.findById(src.getKey()).ifPresentOrElse(existing -> {
                existing.setName(src.getName());
                existing.setFeedUrl(src.getFeedUrl());
                existing.setFetchType(src.getFetchType());
                existing.setKeywords(src.getKeywords());
                existing.setEnabled(true);
                sourceRepo.save(existing);
                log.debug("RSS: refreshed config for '{}'", src.getKey());
            }, () -> {
                sourceRepo.save(src);
                log.info("RSS: seeded source '{}'", src.getKey());
            });
        }
        // Disable removed legacy source if it survived a previous run
        sourceRepo.findById("index_gazdasag").ifPresent(s -> {
            if (s.isEnabled()) {
                s.setEnabled(false);
                sourceRepo.save(s);
                log.info("RSS: disabled legacy source 'index_gazdasag'");
            }
        });
    }

    /** Dispatches to the appropriate fetch implementation. */
    private int fetchSource(RssFeedSource source) throws Exception {
        return source.getFetchType() == FetchType.HTML
            ? fetchHtmlSource(source)
            : fetchRssSource(source);
    }

    // ── RSS (Rome) ────────────────────────────────────────────────────────────

    /**
     * Fetches a standard RSS / Atom feed with Rome, applies optional keyword
     * filtering, persists new articles and advances {@code lastCheckedAt}.
     */
    private int fetchRssSource(RssFeedSource source) throws Exception {
        LocalDateTime cutoff = source.getLastCheckedAt();

        URLConnection conn = new URI(source.getFeedUrl()).toURL().openConnection();
        conn.setConnectTimeout(8_000);
        conn.setReadTimeout(15_000);
        conn.setRequestProperty("User-Agent", "IngatlanRadar/1.0 (RSS reader)");

        SyndFeed feed;
        // XmlReader(InputStream) avoids the deprecated URLConnection overload
        try (XmlReader reader = new XmlReader(conn.getInputStream())) {
            feed = new SyndFeedInput().build(reader);
        }

        int count = 0;
        LocalDateTime latestSeen = cutoff;

        for (SyndEntry entry : feed.getEntries()) {
            String url = entry.getLink();
            if (url == null || url.isBlank()) continue;

            LocalDateTime pubDate = toLocalDateTime(
                entry.getPublishedDate() != null ? entry.getPublishedDate() : entry.getUpdatedDate());

            if (cutoff != null && pubDate != null && !pubDate.isAfter(cutoff)) continue;
            if (articleRepo.existsBySourceKeyAndUrl(source.getKey(), url)) continue;

            String title       = stripHtml(entry.getTitle());
            String description = entry.getDescription() != null
                ? stripHtml(entry.getDescription().getValue()) : null;

            // Keyword filter (skip article if no keyword matches)
            if (!matchesKeywords(source.getKeywords(), title, description)) continue;

            RssArticle article = new RssArticle();
            article.setSourceKey(source.getKey());
            article.setSourceName(source.getName());
            article.setTitle(title);
            article.setUrl(url);
            article.setDescription(description);
            article.setPublishedAt(pubDate);
            article.setFetchedAt(LocalDateTime.now());
            articleRepo.save(article);

            count++;
            if (latestSeen == null || (pubDate != null && pubDate.isAfter(latestSeen))) {
                latestSeen = pubDate;
            }
        }

        advanceCursor(source, cutoff, latestSeen);
        if (count > 0) log.info("RSS: '{}' → {} new article(s)", source.getName(), count);
        return count;
    }

    // ── HTML (Jsoup – allampapirkalkulator.hu) ────────────────────────────────

    /**
     * Fetches an HTML news page and parses {@code <div class="item">} blocks.
     * Expected structure (allampapirkalkulator.hu/hirek):
     * <pre>
     * &lt;div class="item"&gt;
     *   &lt;div class="item-meta"&gt;
     *     &lt;span class="item-date"&gt;Tue, 14 Jul 2026&lt;/span&gt; ...
     *   &lt;/div&gt;
     *   &lt;h2&gt;&lt;a href="https://..."&gt;Title&lt;/a&gt;&lt;/h2&gt;
     *   &lt;p class="item-desc"&gt;Short description…&lt;/p&gt;
     * &lt;/div&gt;
     * </pre>
     * No keyword filtering is applied; every article is accepted.
     * URL-based deduplication prevents re-importing already-seen articles.
     */
    private int fetchHtmlSource(RssFeedSource source) throws Exception {
        Document doc = Jsoup.connect(source.getFeedUrl())
            .userAgent("IngatlanRadar/1.0 (HTML reader)")
            .timeout(15_000)
            .get();

        int count = 0;
        LocalDateTime latestSeen = source.getLastCheckedAt();
        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy", Locale.ENGLISH);

        for (Element item : doc.select("div.item")) {
            Element anchor = item.selectFirst("h2 a");
            if (anchor == null) continue;

            String url   = anchor.attr("href").strip();
            String title = anchor.text().strip();
            if (url.isBlank() || title.isBlank()) continue;

            Element descEl = item.selectFirst("p.item-desc");
            String description = descEl != null ? descEl.text().strip() : null;

            Element dateEl = item.selectFirst("span.item-date");
            LocalDateTime pubDate = null;
            if (dateEl != null) {
                try {
                    pubDate = LocalDate.parse(dateEl.text().strip(), dateFmt).atStartOfDay();
                } catch (Exception e) {
                    log.debug("HTML: unparseable date '{}' in {}", dateEl.text(), url);
                }
            }

            // URL-based deduplication is the primary guard for HTML sources
            // (no precise time → date comparison alone would skip same-day articles)
            if (articleRepo.existsBySourceKeyAndUrl(source.getKey(), url)) continue;

            RssArticle article = new RssArticle();
            article.setSourceKey(source.getKey());
            article.setSourceName(source.getName());
            article.setTitle(title);
            article.setUrl(url);
            article.setDescription(description);
            article.setPublishedAt(pubDate);
            article.setFetchedAt(LocalDateTime.now());
            articleRepo.save(article);

            count++;
            if (latestSeen == null || (pubDate != null && pubDate.isAfter(latestSeen))) {
                latestSeen = pubDate;
            }
        }

        advanceCursor(source, source.getLastCheckedAt(), latestSeen);
        if (count > 0) log.info("HTML: '{}' → {} new article(s)", source.getName(), count);
        return count;
    }

    // ── Shared utilities ──────────────────────────────────────────────────────

    /**
     * Returns {@code true} when:
     * <ul>
     *   <li>{@code keywords} is null or blank (no filter configured), or</li>
     *   <li>at least one keyword appears in {@code title} or {@code description}
     *       (case-insensitive, substring match).</li>
     * </ul>
     */
    private static boolean matchesKeywords(String keywords, String title, String description) {
        if (keywords == null || keywords.isBlank()) return true;
        String haystack = (title != null ? title : "") + " " + (description != null ? description : "");
        haystack = haystack.toLowerCase(Locale.forLanguageTag("hu"));
        for (String kw : keywords.split(",")) {
            String k = kw.strip().toLowerCase(Locale.forLanguageTag("hu"));
            if (!k.isEmpty() && haystack.contains(k)) return true;
        }
        return false;
    }

    /** Advances {@code lastCheckedAt} when a newer article was seen. */
    private void advanceCursor(RssFeedSource source, LocalDateTime oldCutoff, LocalDateTime latestSeen) {
        if (latestSeen != null && (oldCutoff == null || latestSeen.isAfter(oldCutoff))) {
            source.setLastCheckedAt(latestSeen);
            sourceRepo.save(source);
        } else if (oldCutoff == null) {
            source.setLastCheckedAt(LocalDateTime.now());
            sourceRepo.save(source);
        }
    }

    private static LocalDateTime toLocalDateTime(Date date) {
        if (date == null) return null;
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
    }

    /** Very light HTML tag stripper for RSS feed titles / descriptions. */
    private static String stripHtml(String html) {
        if (html == null) return null;
        return html.replaceAll("<[^>]+>", "")
                   .replace("&amp;", "&")
                   .replace("&lt;", "<")
                   .replace("&gt;", ">")
                   .replace("&nbsp;", " ")
                   .replaceAll("\\s{2,}", " ")
                   .strip();
    }
}

