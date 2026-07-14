package dev.attilatorok.radar.api.news;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Configuration record for one RSS feed source.
 *
 * <p>{@link #lastCheckedAt} is updated after every successful poll so that the
 * next run only fetches articles published <em>after</em> this timestamp.
 * This makes fetching fully incremental even when the backend is restarted
 * infrequently (the OS drives the scraper; the backend is ephemeral).</p>
 *
 * <p>{@link #keywords} is a comma-separated list of Hungarian keywords.
 * When non-null, only articles whose title or description contains at least
 * one keyword (case-insensitive, substring) are persisted.
 * A {@code null} value disables filtering – every article is accepted.</p>
 */
@Entity
@Table(name = "rss_feed_sources")
@Getter
@Setter
@NoArgsConstructor
public class RssFeedSource {

    /** Short identifier, e.g. {@code "portfolio_ingatlan"}. */
    @Id
    private String key;

    /** Human-readable name shown in the UI. */
    private String name;

    /** Full URL of the RSS/Atom feed or the HTML news page. */
    @Column(name = "feed_url", nullable = false, length = 2048)
    private String feedUrl;

    /**
     * Determines how this source is fetched and parsed.
     * Defaults to {@link FetchType#RSS}.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "fetch_type", nullable = false, length = 10)
    private FetchType fetchType = FetchType.RSS;

    /**
     * Comma-separated keyword list for inclusion filtering.
     * {@code null} means accept every article (no filtering).
     */
    @Column(name = "keywords", columnDefinition = "TEXT")
    private String keywords;

    /**
     * Timestamp of the most-recently seen article in this feed.
     * {@code null} means the feed has never been fetched – all articles will be imported.
     */
    @Column(name = "last_checked_at")
    private LocalDateTime lastCheckedAt;

    /** Set to {@code false} to skip a broken or unwanted feed without deleting its record. */
    @Column(nullable = false)
    private boolean enabled = true;

    /** Full constructor used when seeding default sources. */
    public RssFeedSource(String key, String name, String feedUrl, FetchType fetchType, String keywords) {
        this.key       = key;
        this.name      = name;
        this.feedUrl   = feedUrl;
        this.fetchType = fetchType;
        this.keywords  = keywords;
    }

    /** Backwards-compatible convenience constructor (RSS, no keyword filter). */
    public RssFeedSource(String key, String name, String feedUrl) {
        this(key, name, feedUrl, FetchType.RSS, null);
    }
}
