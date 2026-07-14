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

    /** Full URL of the RSS/Atom feed. */
    @Column(name = "feed_url", nullable = false, length = 2048)
    private String feedUrl;

    /**
     * Timestamp of the most-recently seen article in this feed.
     * {@code null} means the feed has never been fetched – all articles will be imported.
     */
    @Column(name = "last_checked_at")
    private LocalDateTime lastCheckedAt;

    /** Set to {@code false} to skip a broken or unwanted feed without deleting its record. */
    @Column(nullable = false)
    private boolean enabled = true;

    public RssFeedSource(String key, String name, String feedUrl) {
        this.key     = key;
        this.name    = name;
        this.feedUrl = feedUrl;
    }
}

