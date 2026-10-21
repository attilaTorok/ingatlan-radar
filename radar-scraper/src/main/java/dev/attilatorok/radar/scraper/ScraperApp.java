package dev.attilatorok.radar.scraper;

import dev.attilatorok.radar.scraper.config.AppConfig;
import dev.attilatorok.radar.scraper.db.DatabaseManager;
import dev.attilatorok.radar.scraper.model.ScrapedListing;
import dev.attilatorok.radar.scraper.scraping.PlaywrightScraper;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Application entry-point.
 *
 * <p>Orchestrates the full scraping run:
 * <ol>
 *   <li>Initialise DB schema (idempotent – safe to run every time).</li>
 *   <li>Load the IDs of all listings the user has already discarded in the UI.</li>
 *   <li>Run the Playwright scraper, skipping any discarded listing immediately
 *       after each page is extracted, and persisting each filter's listings
 *       (new inserts + price-change tracking) as soon as that filter is done.</li>
 * </ol>
 */
@Slf4j
public class ScraperApp {

    public static void main(String[] args) {
        log.info("=== ingatlan-radar scraper starting ===");

        AppConfig config = new AppConfig();

        try (PlaywrightScraper scraper = new PlaywrightScraper(config);
             DatabaseManager   db      = new DatabaseManager(config)) {

            // 1 – Ensure tables exist and are aligned with the JPA entity schema
            db.initSchema();

            // 2 – Load discarded IDs so we can skip them during scraping
            Set<String> discardedIds = db.loadDiscardedIds();

            // 3+4 – Scrape all configured filter URLs, buffering each filter's results in the
            //       staging DB as soon as it is done, so a block or crash later loses nothing
            int[] totals = new int[3];
            List<ScrapedListing> listings = scraper.scrapeAllPages(discardedIds, (filterUrl, found) -> {
                DatabaseManager.PersistenceResult r = db.persistListings(found, discardedIds);
                totals[0] += r.newStaged();
                totals[1] += r.priceChanges();
                totals[2] += r.skipped();
                log.info("  Saved: {} new listing(s), {} price change(s).", r.newStaged(), r.priceChanges());
            });
            log.info("=== Total scraped: {} active listing(s) across all filter(s). ===", listings.size());
            log.info("Done – {} new listing(s) staged, {} price change(s) staged, {} skipped.",
                    totals[0], totals[1], totals[2]);

            // 5 – Compare scraped IDs against the full staging DB to detect removed listings.
            if (scraper.isStoppedEarly()) {
                log.info("Run was stopped before all filters were scraped – skipping possibly-removed check.");
            } else {
                Set<String> scrapedIds = listings.stream()
                        .map(ScrapedListing::id)
                        .collect(Collectors.toSet());
                DatabaseManager.PossiblyRemovedResult removedResult = db.markPossiblyRemoved(scrapedIds);
                log.info("Possibly-removed check – {} newly flagged, {} flag(s) cleared.",
                        removedResult.markedRemoved(), removedResult.markedBack());
            }

        } catch (Exception e) {
            log.error("Fatal error during scraping run.", e);
            System.exit(1);
        }

        log.info("=== ingatlan-radar scraper finished ===");
    }
}
