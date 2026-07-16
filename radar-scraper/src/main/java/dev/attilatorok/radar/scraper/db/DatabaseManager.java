package dev.attilatorok.radar.scraper.db;

import dev.attilatorok.radar.scraper.config.AppConfig;
import dev.attilatorok.radar.scraper.model.ScrapedListing;
import lombok.extern.slf4j.Slf4j;

import java.sql.*;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Manages the scraper's own <em>local</em> H2 staging database.
 *
 * <h2>Why a separate staging database?</h2>
 * <p>The production database (PostgreSQL) requires its server process to be running.
 * The scraper is a scheduled standalone jar that may execute while the application
 * and its database are both offline.  To decouple the two, the scraper writes
 * exclusively to a local H2 file ({@code ~/radar-scraper-staging}) which is always
 * accessible regardless of any other process.</p>
 *
 * <h2>Schema</h2>
 * <ul>
 *   <li>{@code STAGING_LISTING} – buffered listings awaiting import into the main DB.</li>
 *   <li>{@code STAGING_PRICE_HISTORY} – buffered price events awaiting import.</li>
 *   <li>{@code DISCARDED_ID_CACHE} – local copy of IDs the user discarded in the UI,
 *       refreshed by the backend on every startup so the scraper can skip them.</li>
 * </ul>
 *
 * <h2>Data flow</h2>
 * <pre>
 *   Scraper run:
 *     loadDiscardedIds()          ← reads DISCARDED_ID_CACHE
 *     scrapeAllPages(discardedIds)
 *     persistListings(listings)   → writes STAGING_LISTING / STAGING_PRICE_HISTORY
 *
 *   Backend startup (ScraperStagingImporter):
 *     reads STAGING_LISTING / STAGING_PRICE_HISTORY  → upserts into main DB
 *     reads main DB DISCARDED status                 → writes DISCARDED_ID_CACHE
 * </pre>
 *
 * <p>Implements {@link AutoCloseable} for use in a try-with-resources block.
 */
@Slf4j
public class DatabaseManager implements AutoCloseable {

    private final Connection conn;

    public DatabaseManager(AppConfig config) throws SQLException {
        conn = DriverManager.getConnection(config.getDbUrl(), config.getDbUser(), config.getDbPassword());
        log.info("Connected to staging DB: {}", config.getDbUrl());
    }

    // -------------------------------------------------------------------------
    // Schema
    // -------------------------------------------------------------------------

    /**
     * Creates all staging tables if they do not yet exist (idempotent).
     * Safe to call on every scraper run.
     */
    public void initSchema() throws SQLException {
        try (Statement stmt = conn.createStatement()) {

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS STAGING_LISTING (
                        id               VARCHAR(255)  NOT NULL PRIMARY KEY,
                        url              VARCHAR(1000) NOT NULL,
                        location         VARCHAR(500),
                        size             VARCHAR(200),
                        plot_area        VARCHAR(200),
                        rooms            VARCHAR(50),
                        coordinates      VARCHAR(100),
                        image_url        VARCHAR(1000),
                        first_scraped    TIMESTAMP     NOT NULL DEFAULT NOW(),
                        last_scraped     TIMESTAMP     NOT NULL DEFAULT NOW(),
                        imported         BOOLEAN       NOT NULL DEFAULT FALSE,
                        possibly_removed BOOLEAN       NOT NULL DEFAULT FALSE
                    )
                    """);
            // Migrate existing tables that may not have the newer columns yet
            stmt.execute("ALTER TABLE STAGING_LISTING ADD COLUMN IF NOT EXISTS plot_area VARCHAR(200)");
            stmt.execute("ALTER TABLE STAGING_LISTING ADD COLUMN IF NOT EXISTS rooms VARCHAR(50)");
            stmt.execute("ALTER TABLE STAGING_LISTING ADD COLUMN IF NOT EXISTS possibly_removed BOOLEAN NOT NULL DEFAULT FALSE");

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS STAGING_PRICE_HISTORY (
                        id          BIGINT AUTO_INCREMENT PRIMARY KEY,
                        listing_id  VARCHAR(255) NOT NULL REFERENCES STAGING_LISTING(id),
                        price       VARCHAR(200),
                        observed_at TIMESTAMP    NOT NULL DEFAULT NOW(),
                        imported    BOOLEAN      NOT NULL DEFAULT FALSE
                    )
                    """);

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS DISCARDED_ID_CACHE (
                        id        VARCHAR(255) NOT NULL PRIMARY KEY,
                        cached_at TIMESTAMP    NOT NULL DEFAULT NOW()
                    )
                    """);
        }
        log.info("Staging schema ready (STAGING_LISTING, STAGING_PRICE_HISTORY, DISCARDED_ID_CACHE).");
    }

    // -------------------------------------------------------------------------
    // Pre-scrape helpers
    // -------------------------------------------------------------------------

    /**
     * Returns the locally-cached set of discarded listing IDs.
     *
     * <p>This cache is populated by the backend's {@code ScraperStagingImporter}
     * each time the application starts.  If the cache is empty (e.g. on the very
     * first run before the backend has ever started), all listings are treated as
     * active and the backend will mark them correctly after the first sync.</p>
     */
    public Set<String> loadDiscardedIds() throws SQLException {
        Set<String> ids = new HashSet<>();
        try (Statement stmt = conn.createStatement();
             ResultSet rs  = stmt.executeQuery("SELECT id FROM DISCARDED_ID_CACHE")) {
            while (rs.next()) {
                ids.add(rs.getString("id"));
            }
        }
        log.info("Loaded {} discarded ID(s) from local cache.", ids.size());
        return Set.copyOf(ids);
    }

    // -------------------------------------------------------------------------
    // Persistence
    // -------------------------------------------------------------------------

    /**
     * Buffers a batch of scraped listings in the local staging database.
     *
     * <ul>
     *   <li>New listings → INSERT into {@code STAGING_LISTING} (imported=false)
     *       and initial price into {@code STAGING_PRICE_HISTORY}.</li>
     *   <li>Known listings, price unchanged → update {@code last_scraped} only.</li>
     *   <li>Known listings, price changed → update {@code last_scraped} and append
     *       a new {@code STAGING_PRICE_HISTORY} row (imported=false).</li>
     * </ul>
     *
     * <p>Listings in {@code discardedIds} are skipped as a safety net (they should
     * already have been filtered out by the scraper before reaching this method).
     *
     * @param listings     listings collected this run
     * @param discardedIds IDs to unconditionally skip (from {@link #loadDiscardedIds()})
     * @return summary of what was written
     */
    public PersistenceResult persistListings(List<ScrapedListing> listings,
                                              Set<String> discardedIds) throws SQLException {
        int newStaged    = 0;
        int priceChanges = 0;
        int skipped      = 0;

        for (ScrapedListing listing : listings) {
            if (discardedIds.contains(listing.id())) {
                skipped++;
                continue;
            }

            if (!existsInStaging(listing.id())) {
                insertStagingListing(listing);
                insertStagingPrice(listing.id(), listing.price());
                newStaged++;
                log.debug("Staged new listing: {}", listing.id());
            } else {
                updateLastScraped(listing.id());
                String latestPrice = getStagingLatestPrice(listing.id());
                if (!listing.price().equals(latestPrice)) {
                    insertStagingPrice(listing.id(), listing.price());
                    priceChanges++;
                    log.info("Staged price change for {}: '{}' → '{}'",
                            listing.id(), latestPrice, listing.price());
                }
            }
        }

        if (skipped > 0) log.info("Skipped {} discarded listing(s).", skipped);
        log.info("Staging complete: {} new listing(s) buffered, {} price change(s) buffered.",
                newStaged, priceChanges);
        return new PersistenceResult(newStaged, priceChanges, skipped);
    }

    // -------------------------------------------------------------------------
    // Private SQL helpers
    // -------------------------------------------------------------------------

    private boolean existsInStaging(String id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT 1 FROM STAGING_LISTING WHERE id = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
        }
    }

    private void insertStagingListing(ScrapedListing p) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO STAGING_LISTING
                    (id, url, location, size, plot_area, rooms, coordinates, image_url, first_scraped, last_scraped, imported)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW(), FALSE)
                """)) {
            ps.setString(1, p.id());
            ps.setString(2, p.url());
            ps.setString(3, p.location());
            ps.setString(4, p.size());
            ps.setString(5, p.plotArea());
            ps.setString(6, p.rooms());
            ps.setString(7, p.coordinates());
            ps.setString(8, p.imageUrl());
            ps.executeUpdate();
        }
    }

    private void updateLastScraped(String id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE STAGING_LISTING SET last_scraped = NOW() WHERE id = ?")) {
            ps.setString(1, id);
            ps.executeUpdate();
        }
    }

    private void insertStagingPrice(String listingId, String price) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO STAGING_PRICE_HISTORY (listing_id, price, observed_at, imported) " +
                "VALUES (?, ?, NOW(), FALSE)")) {
            ps.setString(1, listingId);
            ps.setString(2, price);
            ps.executeUpdate();
        }
    }

    private String getStagingLatestPrice(String listingId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                SELECT price FROM STAGING_PRICE_HISTORY
                WHERE listing_id = ?
                ORDER BY observed_at DESC
                LIMIT 1
                """)) {
            ps.setString(1, listingId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("price") : null;
            }
        }
    }

    // -------------------------------------------------------------------------

    @Override
    public void close() throws SQLException {
        if (conn != null && !conn.isClosed()) {
            conn.close();
            log.debug("Staging DB connection closed.");
        }
    }

    // -------------------------------------------------------------------------

    /**
     * After every successful scrape, compares the scraped IDs against all
     * non-discarded listings already in the staging DB.
     *
     * <ul>
     *   <li>A listing present in staging but absent from this scrape run →
     *       {@code possibly_removed = true}</li>
     *   <li>A listing that reappears after having been flagged →
     *       {@code possibly_removed = false} (flag cleared)</li>
     * </ul>
     *
     * <p>If {@code scrapedIds} is empty (i.e. the scrape failed completely) the
     * method does nothing to avoid false positives.</p>
     */
    public PossiblyRemovedResult markPossiblyRemoved(Set<String> scrapedIds) throws SQLException {
        if (scrapedIds.isEmpty()) {
            log.info("Scrape returned no listings – skipping possibly-removed check to avoid false positives.");
            return new PossiblyRemovedResult(0, 0);
        }

        // Load all non-discarded staging IDs with their current flag value.
        Map<String, Boolean> stagingFlags = new HashMap<>();
        try (Statement s = conn.createStatement();
             ResultSet rs = s.executeQuery("""
                     SELECT id, possibly_removed FROM STAGING_LISTING
                     WHERE id NOT IN (SELECT id FROM DISCARDED_ID_CACHE)
                     """)) {
            while (rs.next()) {
                stagingFlags.put(rs.getString("id"), rs.getBoolean("possibly_removed"));
            }
        }

        int markedRemoved = 0;
        int markedBack    = 0;

        for (Map.Entry<String, Boolean> entry : stagingFlags.entrySet()) {
            String  id              = entry.getKey();
            boolean currentlyMarked = entry.getValue();
            boolean missingThisRun  = !scrapedIds.contains(id);

            if (missingThisRun && !currentlyMarked) {
                setPossiblyRemoved(id, true);
                markedRemoved++;
                log.info("Listing {} not seen in this scrape run – marked as possibly removed.", id);
            } else if (!missingThisRun && currentlyMarked) {
                setPossiblyRemoved(id, false);
                markedBack++;
                log.info("Listing {} reappeared – possibly-removed flag cleared.", id);
            }
        }

        log.info("Possibly-removed sync: {} newly flagged, {} flag(s) cleared (reappeared).",
                markedRemoved, markedBack);
        return new PossiblyRemovedResult(markedRemoved, markedBack);
    }

    private void setPossiblyRemoved(String id, boolean value) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE STAGING_LISTING SET possibly_removed = ? WHERE id = ?")) {
            ps.setBoolean(1, value);
            ps.setString(2, id);
            ps.executeUpdate();
        }
    }

    // -------------------------------------------------------------------------

    /**
     * @param newStaged    new listings written to the staging buffer
     * @param priceChanges price-change events written to the staging buffer
     * @param skipped      listings skipped because they are discarded
     */
    public record PersistenceResult(int newStaged, int priceChanges, int skipped) {}

    /**
     * @param markedRemoved listings newly flagged as possibly removed
     * @param markedBack    listings whose possibly-removed flag was cleared (they reappeared)
     */
    public record PossiblyRemovedResult(int markedRemoved, int markedBack) {}
}
