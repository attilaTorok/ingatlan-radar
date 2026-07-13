package dev.attilatorok.radar.scraper.model;

/**
 * Immutable value object representing a single property listing scraped from ingatlan.com.
 *
 * <p>Renamed from {@code PropertyListing} to avoid confusion with the JPA entity
 * {@code dev.attilatorok.radar.property.entity.PropertyListing} that lives in the backend.</p>
 *
 * @param id           Unique listing identifier (ingatlan.com internal ID)
 * @param url          Full href to the listing detail page
 * @param price        Total asking price (e.g. "89,90 M Ft")
 * @param location     Human-readable address / city label extracted from the card
 * @param size         Floor area / Alapterület (e.g. "140 m²")
 * @param plotArea     Plot area / Telekterület (e.g. "853 m²"), empty if not shown
 * @param rooms        Number of rooms / Szobák (e.g. "4"), empty if not shown
 * @param coordinates  Latitude and longitude joined as "lat,lng", or empty string when unavailable
 * @param imageUrl     Thumbnail image URL (first image from the listing card)
 */
public record ScrapedListing(
        String id,
        String url,
        String price,
        String location,
        String size,
        String plotArea,
        String rooms,
        String coordinates,
        String imageUrl
) {}

