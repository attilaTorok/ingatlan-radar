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
 *       after each page is extracted.</li>
 *   <li>Persist the remaining listings (new inserts + price-change tracking).</li>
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

            // 3 – Scrape; discarded listings are filtered out page-by-page
            List<ScrapedListing> listings = scraper.scrapeAllPages(discardedIds);
            log.info("Scraped {} active listing(s) in total.", listings.size());

            // 4 – Buffer in staging DB (new listings + price changes); discardedIds as safety net
            DatabaseManager.PersistenceResult result = db.persistListings(listings, discardedIds);
            log.info("Done – {} new listing(s) staged, {} price change(s) staged, {} skipped.",
                    result.newStaged(), result.priceChanges(), result.skipped());

            // 5 – Compare scraped IDs against the full staging DB to detect removed listings.
            //     Only makes sense for a full run starting at page 1 – when start.page > 1
            //     we have only a partial view, so flagging everything else as "removed"
            //     would produce false positives for all listings on the skipped pages.
            if (config.getStartPage() <= 1) {
                Set<String> scrapedIds = listings.stream()
                        .map(ScrapedListing::id)
                        .collect(Collectors.toSet());
                DatabaseManager.PossiblyRemovedResult removedResult = db.markPossiblyRemoved(scrapedIds);
                log.info("Possibly-removed check – {} newly flagged, {} flag(s) cleared.",
                        removedResult.markedRemoved(), removedResult.markedBack());
            } else {
                log.info("Possibly-removed check skipped (partial run starting at page {}).",
                        config.getStartPage());
            }

        } catch (Exception e) {
            log.error("Fatal error during scraping run.", e);
            System.exit(1);
        }

        log.info("=== ingatlan-radar scraper finished ===");
    }
}
