package dev.attilatorok.radar.api.news;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A single article fetched from an RSS feed.
 *
 * <p>{@code sourceKey + url} form a natural unique key – the unique constraint
 * prevents duplicate imports when a feed is polled multiple times.</p>
 */
@Entity
@Table(name = "rss_articles",
       uniqueConstraints = @UniqueConstraint(columnNames = {"source_key", "url"}))
@Getter
@Setter
@NoArgsConstructor
public class RssArticle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Matches {@link RssFeedSource#key}. */
    @Column(name = "source_key", nullable = false)
    private String sourceKey;

    @Column(name = "source_name", nullable = false)
    private String sourceName;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, length = 2048)
    private String url;

    @Column(columnDefinition = "TEXT")
    private String description;

    /** Publication date from the feed; may be null if the feed omits it. */
    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    /** When this record was written to the DB. */
    @Column(name = "fetched_at", nullable = false)
    private LocalDateTime fetchedAt;
}

