package dev.attilatorok.radar.ui.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * JPA entity that mirrors the {@code PROPERTY_LISTING} table created by the scraper.
 *
 * <p>The {@code status} column is the only column that the UI manages itself;
 * all other columns are populated exclusively by the scraper.
 * Hibernate's {@code ddl-auto: update} will add the column on first start-up.
 */
@Entity
@Table(name = "PROPERTY_LISTING")
@Getter
@Setter
@NoArgsConstructor
public class PropertyListing {

    @Id
    private String id;

    @Column(nullable = false)
    private String url;

    private String location;
    private String size;
    private String coordinates;

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "discovered_at")
    private LocalDateTime discoveredAt;

    /**
     * User-assigned status – {@code null} means untouched (normal active listing).
     * Stored as a VARCHAR so existing rows with no value read back as {@code null}.
     */
    @Enumerated(EnumType.STRING)
    private ListingStatus status;

    /**
     * Price history ordered newest-first.
     * EAGER is acceptable here because this is a small local dashboard.
     */
    @OneToMany(mappedBy = "listing", fetch = FetchType.EAGER)
    @OrderBy("recordedAt DESC")
    private List<PriceHistory> priceHistory = new ArrayList<>();

    // -----------------------------------------------------------------
    // View helpers (used directly in Thymeleaf templates)
    // -----------------------------------------------------------------

    /** The most recently recorded price, or empty string if none. */
    public String getLatestPrice() {
        return priceHistory.isEmpty() ? "" : priceHistory.get(0).getPrice();
    }

    /**
     * The very first recorded price (oldest entry).
     * Returned only when the price has changed at least once, otherwise empty.
     */
    public String getOriginalPrice() {
        return priceHistory.size() > 1
                ? priceHistory.get(priceHistory.size() - 1).getPrice()
                : "";
    }

    /** {@code true} when the price has been updated at least once since discovery. */
    public boolean isPriceChanged() {
        return priceHistory.size() > 1;
    }

    /** How many distinct price points have been recorded. */
    public int getPriceChangeCount() {
        return Math.max(0, priceHistory.size() - 1);
    }

    /** {@code discovered_at} formatted as {@code yyyy-MM-dd} for display. */
    public String getFormattedDiscoveredAt() {
        return discoveredAt != null
                ? discoveredAt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
                : "";
    }

    public boolean isHighlighted() {
        return ListingStatus.HIGHLIGHTED == status;
    }

    public boolean isDiscarded() {
        return ListingStatus.DISCARDED == status;
    }
}

