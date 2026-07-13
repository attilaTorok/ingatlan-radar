package dev.attilatorok.radar.scraper.model;

/**
 * Immutable value object representing a single property listing scraped from ingatlan.com.
 *
 * <p>Renamed from {@code PropertyListing} to avoid confusion with the JPA entity
 * {@code dev.attilatorok.radar.property.entity.PropertyListing} that lives in the backend.</p>
 *
 * @param id           Unique listing identifier (ingatlan.com internal ID)
 * @param url          Full href to the listing detail page
 * @param price        Raw price string as shown on the listing card (e.g. "65 000 000 Ft")
 * @param location     Human-readable address / city label extracted from the card
 * @param size         Floor area string as shown on the card (e.g. "120 m²")
 * @param coordinates  Latitude and longitude joined as "lat,lng", or empty string when unavailable
 * @param imageUrl     Thumbnail image URL (first image from the listing card)
 */
public record ScrapedListing(
        String id,
        String url,
        String price,
        String location,
        String size,
        String coordinates,
        String imageUrl
) {}

