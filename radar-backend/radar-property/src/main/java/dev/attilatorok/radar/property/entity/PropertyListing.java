package dev.attilatorok.radar.property.entity;

import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Mirrors the {@code PROPERTY_LISTING} table written by the scraper.
 * The {@code status} column is the only field managed by this backend;
 * Hibernate's {@code ddl-auto: update} adds it on first startup.
 */
@Entity
@Table(name = "property_listings")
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

    @Column(name = "plot_area")
    private String plotArea;

    private String rooms;
    private String coordinates;

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "discovered_at")
    private LocalDateTime discoveredAt;

    /** Managed by the UI – null means the listing is in the default active view. */
    @Enumerated(EnumType.STRING)
    private ListingStatus status;

    /** Free-text notes added via the UI. Stored as TEXT so no length cap. */
    @Column(columnDefinition = "TEXT")
    private String notes;

    /**
     * Set to {@code true} by the scraper when a listing that was previously
     * seen no longer appears in ingatlan.com search results.
     * Cleared automatically if the listing reappears.
     * Displayed in the UI as "Lehetséges hogy már nem létezik".
     */
    @Column(name = "possibly_removed", nullable = false)
    private boolean possiblyRemoved = false;

    @JsonManagedReference
    @OneToMany(mappedBy = "listing", fetch = FetchType.EAGER)
    @OrderBy("recordedAt DESC")
    private List<PriceHistory> priceHistory = new ArrayList<>();

    // ------------------------------------------------------------------
    // Convenience read-only helpers for JSON serialization
    // ------------------------------------------------------------------

    public String getLatestPrice() {
        return priceHistory.isEmpty() ? "" : priceHistory.get(0).getPrice();
    }

    public String getOriginalPrice() {
        return priceHistory.size() > 1
                ? priceHistory.get(priceHistory.size() - 1).getPrice()
                : "";
    }

    public int getPriceChangeCount() {
        return Math.max(0, priceHistory.size() - 1);
    }
}

