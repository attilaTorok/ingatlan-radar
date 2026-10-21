package dev.attilatorok.radar.property.service;

import dev.attilatorok.radar.property.entity.ListingStatus;
import dev.attilatorok.radar.property.entity.PriceHistory;
import dev.attilatorok.radar.property.entity.PropertyListing;
import dev.attilatorok.radar.property.repository.PriceHistoryRepository;
import dev.attilatorok.radar.property.repository.PropertyListingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.HashMap;

/**
 * Imports buffered scraper data from the local H2 staging database into the
 * application's main database, then refreshes the discarded-ID cache so the
 * next scraper run can skip already-discarded listings without ever connecting
 * to the main database.
 *
 * <h2>When does this run?</h2>
 * <p>Automatically every time the backend application starts
 * ({@link ApplicationStartedEvent}), and after every scraper run started from the
 * admin page (see {@link #sync()}).  If the staging file does not exist yet
 * (first run before the scraper has ever executed) the method exits silently.</p>
 *
 * <h2>Import guarantees</h2>
 * <ul>
 *   <li>Each listing is only inserted into the main DB once
 *       ({@link PropertyListingRepository#existsById} guard).</li>
 *   <li>Price events are deduplicated: a new {@code PriceHistory} row is only
 *       added when the price differs from the current latest price in the main DB,
 *       preventing duplicate consecutive entries even if the import runs twice
 *       for the same staging records.</li>
 *   <li>Staging records are marked {@code imported = TRUE} only after the main-DB
 *       write succeeds.  A failed write leaves the record as non-imported so it
 *       will be retried on the next startup.</li>
 * </ul>
 *
 * <h2>Configuration (application.yaml)</h2>
 * <pre>
 * scraper:
 *   staging:
 *     enabled: true
 *     db-url: "jdbc:h2:file:~/radar-scraper-staging;AUTO_SERVER=TRUE;MODE=REGULAR"
 *     db-user: sa
 *     db-password: ""
 * </pre>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScraperStagingImporter {

    private final PropertyListingRepository listingRepo;
    private final PriceHistoryRepository    priceHistoryRepo;

    @Value("${scraper.staging.enabled:true}")
    private boolean enabled;

    @Value("${scraper.staging.db-url:}")
    private String dbUrl;

    @Value("${scraper.staging.db-user:sa}")
    private String dbUser;

    @Value("${scraper.staging.db-password:}")
    private String dbPassword;

    // -------------------------------------------------------------------------
    // Entry point
    // -------------------------------------------------------------------------

    /** Summary of one staging sync; all zero when the sync was skipped or failed. */
    public record SyncResult(int listings, int priceEvents, int discarded, int removedFlags) {
        static final SyncResult EMPTY = new SyncResult(0, 0, 0, 0);
    }

    @EventListener(ApplicationStartedEvent.class)
    public void onStartup() {
        try {
            sync();
        } catch (IllegalStateException ignored) {
            // already logged – the app keeps running without the sync
        }
    }

    /**
     * Imports pending staging data into the main DB.  Called on startup and after
     * every scraper run triggered from the admin page.
     */
    public synchronized SyncResult sync() {
        if (!enabled) {
            log.info("Scraper staging sync disabled (scraper.staging.enabled=false).");
            return SyncResult.EMPTY;
        }
        if (dbUrl == null || dbUrl.isBlank()) {
            log.info("Scraper staging sync skipped – no db-url configured.");
            return SyncResult.EMPTY;
        }

        log.info("Starting scraper staging sync from: {}", dbUrl);
        try (Connection conn = DriverManager.getConnection(dbUrl, dbUser, dbPassword)) {
            if (!stagingTablesExist(conn)) {
                log.info("Staging tables not found – scraper has not run yet, skipping sync.");
                ensureStagingTables(conn); // create them ready for the first scraper run
                return SyncResult.EMPTY;
            }

            // Always apply column migrations so new fields don't break the SELECT
            migrateStagingColumns(conn);

            int listings  = importListings(conn);
            int prices    = importPriceEvents(conn);
            int discarded = refreshDiscardedCache(conn);
            int removedFlags = syncPossiblyRemovedFlags(conn);

            log.info("Staging sync complete: {} listing(s) imported, {} price event(s) imported, "
                    + "{} discarded ID(s) cached, {} possibly-removed flag(s) synced.",
                    listings, prices, discarded, removedFlags);
            return new SyncResult(listings, prices, discarded, removedFlags);

        } catch (Exception ex) {
            log.error("Scraper staging sync failed – app continues without it.", ex);
            throw new IllegalStateException("Staging sync failed: " + ex.getMessage(), ex);
        }
    }

    // -------------------------------------------------------------------------
    // Schema helpers
    // -------------------------------------------------------------------------

    private boolean stagingTablesExist(Connection conn) throws SQLException {
        DatabaseMetaData meta = conn.getMetaData();
        try (ResultSet rs = meta.getTables(null, null, "STAGING_LISTING", new String[]{"TABLE"})) {
            return rs.next();
        }
    }

    /** Idempotent: adds new columns to existing staging tables so old staging files stay compatible. */
    private void migrateStagingColumns(Connection conn) throws SQLException {
        try (Statement s = conn.createStatement()) {
            s.execute("ALTER TABLE STAGING_LISTING ADD COLUMN IF NOT EXISTS plot_area VARCHAR(200)");
            s.execute("ALTER TABLE STAGING_LISTING ADD COLUMN IF NOT EXISTS rooms VARCHAR(50)");
            s.execute("ALTER TABLE STAGING_LISTING ADD COLUMN IF NOT EXISTS possibly_removed BOOLEAN NOT NULL DEFAULT FALSE");
        }
    }

    private void ensureStagingTables(Connection conn) throws SQLException {
        try (Statement s = conn.createStatement()) {
            s.execute("""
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
                    )""");
            // Migrate tables that existed before newer columns were added
            s.execute("ALTER TABLE STAGING_LISTING ADD COLUMN IF NOT EXISTS plot_area VARCHAR(200)");
            s.execute("ALTER TABLE STAGING_LISTING ADD COLUMN IF NOT EXISTS rooms VARCHAR(50)");
            s.execute("ALTER TABLE STAGING_LISTING ADD COLUMN IF NOT EXISTS possibly_removed BOOLEAN NOT NULL DEFAULT FALSE");
            s.execute("""
                    CREATE TABLE IF NOT EXISTS STAGING_PRICE_HISTORY (
                        id          BIGINT AUTO_INCREMENT PRIMARY KEY,
                        listing_id  VARCHAR(255) NOT NULL REFERENCES STAGING_LISTING(id),
                        price       VARCHAR(200),
                        observed_at TIMESTAMP    NOT NULL DEFAULT NOW(),
                        imported    BOOLEAN      NOT NULL DEFAULT FALSE
                    )""");
            s.execute("""
                    CREATE TABLE IF NOT EXISTS DISCARDED_ID_CACHE (
                        id        VARCHAR(255) NOT NULL PRIMARY KEY,
                        cached_at TIMESTAMP    NOT NULL DEFAULT NOW()
                    )""");
        }
        log.info("Staging tables created (first-time setup).");
    }

    // -------------------------------------------------------------------------
    // Import listings
    // -------------------------------------------------------------------------

    private int importListings(Connection conn) throws SQLException {
        int count = 0;

        try (Statement s = conn.createStatement();
             ResultSet rs = s.executeQuery("""
                     SELECT id, url, location, size, plot_area, rooms, coordinates, image_url, first_scraped
                     FROM STAGING_LISTING
                     WHERE imported = FALSE
                     ORDER BY first_scraped ASC
                     """)) {

            while (rs.next()) {
                String id = rs.getString("id");

                if (listingRepo.existsById(id)) {
                    markListingImported(conn, id);
                    continue;
                }

                PropertyListing pl = new PropertyListing();
                pl.setId(id);
                pl.setUrl(rs.getString("url"));
                pl.setLocation(rs.getString("location"));
                pl.setSize(rs.getString("size"));
                pl.setPlotArea(rs.getString("plot_area"));
                pl.setRooms(rs.getString("rooms"));
                pl.setCoordinates(rs.getString("coordinates"));
                pl.setImageUrl(rs.getString("image_url"));
                Timestamp ts = rs.getTimestamp("first_scraped");
                pl.setDiscoveredAt(ts != null ? ts.toLocalDateTime() : LocalDateTime.now());

                try {
                    listingRepo.save(pl);
                    markListingImported(conn, id);
                    count++;
                    log.debug("Imported listing: {}", id);
                } catch (Exception e) {
                    log.warn("Failed to import listing {} – will retry on next startup: {}", id, e.getMessage());
                }
            }
        }
        return count;
    }

    // -------------------------------------------------------------------------
    // Import price events
    // -------------------------------------------------------------------------

    private int importPriceEvents(Connection conn) throws SQLException {
        // Load all unimported price events, grouped by listing, ordered chronologically.
        // We need the ordering to correctly track the "current latest price" as we apply events.
        record PriceEvent(long id, String listingId, String price, LocalDateTime observedAt) {}

        List<PriceEvent> events = new ArrayList<>();
        try (Statement s = conn.createStatement();
             ResultSet rs = s.executeQuery("""
                     SELECT id, listing_id, price, observed_at
                     FROM STAGING_PRICE_HISTORY
                     WHERE imported = FALSE
                     ORDER BY listing_id, observed_at ASC
                     """)) {
            while (rs.next()) {
                Timestamp ts = rs.getTimestamp("observed_at");
                events.add(new PriceEvent(
                        rs.getLong("id"),
                        rs.getString("listing_id"),
                        rs.getString("price"),
                        ts != null ? ts.toLocalDateTime() : LocalDateTime.now()));
            }
        }

        int count = 0;

        // Process events per listing.  Track the "current latest price" locally so
        // consecutive same-price events are deduplicated even within one sync run.
        String currentListingId    = null;
        String currentLatestPrice  = null;
        PropertyListing currentListing = null;

        for (PriceEvent event : events) {

            // Refresh context when we move to a new listing
            if (!event.listingId().equals(currentListingId)) {
                currentListingId = event.listingId();
                currentListing   = listingRepo.findById(currentListingId).orElse(null);
                currentLatestPrice = currentListing != null ? currentListing.getLatestPrice() : null;
            }

            if (currentListing == null) {
                // Listing not yet in main DB (e.g. its STAGING_LISTING row failed to import above)
                log.warn("Skipping price event {} – listing {} not in main DB.", event.id(), event.listingId());
                continue;
            }

            if (!Objects.equals(event.price(), currentLatestPrice)) {
                PriceHistory ph = new PriceHistory();
                ph.setListing(currentListing);
                ph.setPrice(event.price());
                ph.setRecordedAt(event.observedAt());

                try {
                    priceHistoryRepo.save(ph);
                    currentLatestPrice = event.price(); // track locally so next event is compared correctly
                    count++;
                } catch (Exception e) {
                    log.warn("Failed to import price event {} – will retry on next startup: {}", event.id(), e.getMessage());
                    continue; // don't mark as imported
                }
            }

            markPriceEventImported(conn, event.id());
        }

        return count;
    }

    // -------------------------------------------------------------------------
    // Sync possibly-removed flags
    // -------------------------------------------------------------------------

    /**
     * Reads the {@code possibly_removed} flag for every listing in the staging DB
     * and propagates it to the main DB.  Runs in O(1) DB round-trips on the staging
     * side (one SELECT for all rows) and one {@code findAllById} on the main DB side.
     */
    private int syncPossiblyRemovedFlags(Connection conn) throws SQLException {
        // Load all (id → possibly_removed) entries from staging in one query.
        Map<String, Boolean> stagingFlags = new HashMap<>();
        try (Statement s = conn.createStatement();
             ResultSet rs = s.executeQuery("SELECT id, possibly_removed FROM STAGING_LISTING")) {
            while (rs.next()) {
                stagingFlags.put(rs.getString("id"), rs.getBoolean("possibly_removed"));
            }
        }

        if (stagingFlags.isEmpty()) return 0;

        int updated = 0;
        List<PropertyListing> mainListings = listingRepo.findAllById(stagingFlags.keySet());
        for (PropertyListing listing : mainListings) {
            Boolean stagingFlag = stagingFlags.get(listing.getId());
            if (stagingFlag != null && listing.isPossiblyRemoved() != stagingFlag) {
                listing.setPossiblyRemoved(stagingFlag);
                listingRepo.save(listing);
                updated++;
                log.debug("Synced possibly_removed={} for listing {}", stagingFlag, listing.getId());
            }
        }

        if (updated > 0) {
            log.info("Synced possibly-removed flags for {} listing(s).", updated);
        }
        return updated;
    }

    // -------------------------------------------------------------------------
    // Discarded ID cache refresh
    // -------------------------------------------------------------------------

    /**
     * Replaces the entire {@code DISCARDED_ID_CACHE} table in the staging DB with the
     * current set of discarded listing IDs from the main DB.
     *
     * <p>The scraper reads this cache before scraping so it can skip discarded listings
     * even when the main DB (PostgreSQL) is offline.</p>
     *
     * @return number of discarded IDs written to the cache
     */
    private int refreshDiscardedCache(Connection conn) throws SQLException {
        List<String> discardedIds = listingRepo.findIdsByStatus(ListingStatus.DISCARDED);

        try (Statement s = conn.createStatement()) {
            s.execute("DELETE FROM DISCARDED_ID_CACHE");
        }

        if (!discardedIds.isEmpty()) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO DISCARDED_ID_CACHE (id, cached_at) VALUES (?, NOW())")) {
                for (String id : discardedIds) {
                    ps.setString(1, id);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        log.info("Refreshed discarded-ID cache: {} ID(s).", discardedIds.size());
        return discardedIds.size();
    }

    // -------------------------------------------------------------------------
    // Staging mark-as-imported helpers
    // -------------------------------------------------------------------------

    private void markListingImported(Connection conn, String id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE STAGING_LISTING SET imported = TRUE WHERE id = ?")) {
            ps.setString(1, id);
            ps.executeUpdate();
        }
    }

    private void markPriceEventImported(Connection conn, long id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE STAGING_PRICE_HISTORY SET imported = TRUE WHERE id = ?")) {
            ps.setLong(1, id);
            ps.executeUpdate();
        }
    }
}

