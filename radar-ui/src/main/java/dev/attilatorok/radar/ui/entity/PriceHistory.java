package dev.attilatorok.radar.ui.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * JPA entity that mirrors the {@code PRICE_HISTORY} table created by the scraper.
 *
 * <p>This table is append-only from the scraper's perspective; the UI only reads it.
 */
@Entity
@Table(name = "PRICE_HISTORY")
@Getter
@Setter
@NoArgsConstructor
public class PriceHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "listing_id", nullable = false)
    private PropertyListing listing;

    private String price;

    @Column(name = "recorded_at")
    private LocalDateTime recordedAt;
}

