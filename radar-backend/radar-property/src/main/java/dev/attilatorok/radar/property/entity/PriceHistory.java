package dev.attilatorok.radar.property.entity;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** Mirrors the {@code PRICE_HISTORY} table written by the scraper. Read-only from the backend. */
@Entity
@Table(name = "price_histories")
@Getter
@Setter
@NoArgsConstructor
public class PriceHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonBackReference
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "listing_id", nullable = false)
    private PropertyListing listing;

    private String price;

    @Column(name = "recorded_at")
    private LocalDateTime recordedAt;
}

