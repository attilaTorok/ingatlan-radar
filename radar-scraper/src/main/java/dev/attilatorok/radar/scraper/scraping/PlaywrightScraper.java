package dev.attilatorok.radar.scraper.scraping;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import dev.attilatorok.radar.scraper.config.AppConfig;
import dev.attilatorok.radar.scraper.model.ScrapedListing;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Drives a headless Chromium browser via Playwright to extract property listings
 * from ingatlan.com.
 *
 * <p>Listings whose IDs are in the {@code discardedIds} set passed to
 * {@link #scrapeAllPages(Set)} are filtered out immediately after each page is
 * extracted, so they never enter the persistence pipeline at all.
 *
 * <p>Implements {@link AutoCloseable}; the browser and Playwright runtime are shut
 * down cleanly when the instance is closed.
 */
@Slf4j
public class PlaywrightScraper implements AutoCloseable {

    private static final String BASE_URL = "https://ingatlan.com";

    private final AppConfig  config;
    private final Playwright playwright;
    private final Browser    browser;

    public PlaywrightScraper(AppConfig config) {
        this.config     = config;
        this.playwright = Playwright.create();
        this.browser    = playwright.chromium().launch(
                new BrowserType.LaunchOptions().setHeadless(true));
        log.info("Headless Chromium browser launched.");
    }

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Paginates through all result pages of the configured filter URL and returns
     * every {@link ScrapedListing} found, excluding any whose ID appears in
     * {@code discardedIds}.
     *
     * @param discardedIds set of listing IDs that have been discarded by the user;
     *                     these are skipped right after page extraction so they do
     *                     not accumulate in memory or reach the database
     */
    public List<ScrapedListing> scrapeAllPages(Set<String> discardedIds) {
        List<ScrapedListing> all = new ArrayList<>();

        BrowserContext context = browser.newContext(
                new Browser.NewContextOptions()
                        .setUserAgent(
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                                "AppleWebKit/537.36 (KHTML, like Gecko) " +
                                "Chrome/126.0.0.0 Safari/537.36")
                        .setViewportSize(1440, 900));

        Page page = context.newPage();

        // Abort binary asset requests to speed up page loads.
        // Thumbnail URLs are still captured from the DOM (data-src attributes),
        // so no image data actually needs to be downloaded.
        page.route("**/*.{png,jpg,jpeg,gif,webp,svg,woff,woff2,ttf,eot}", Route::abort);

        String currentUrl = config.getFilterUrl();
        int    pageNum    = 1;

        while (currentUrl != null && pageNum <= config.getMaxPages()) {
            log.info("Scraping page {}: {}", pageNum, currentUrl);

            page.navigate(currentUrl);

            if (!waitForListings(page, pageNum)) {
                break;
            }

            page.waitForLoadState(LoadState.NETWORKIDLE,
                    new Page.WaitForLoadStateOptions().setTimeout(15_000));

            List<ScrapedListing> pageListings = extractListings(page);

            // Filter out discarded listings immediately after extraction
            List<ScrapedListing> activeListings = pageListings.stream()
                    .filter(l -> !discardedIds.contains(l.id()))
                    .toList();

            int filteredOut = pageListings.size() - activeListings.size();
            if (filteredOut > 0) {
                log.debug("Page {} – skipped {} discarded listing(s).", pageNum, filteredOut);
            }
            log.info("Page {} – extracted {} listing(s) ({} active after filtering).",
                    pageNum, pageListings.size(), activeListings.size());

            all.addAll(activeListings);

            currentUrl = resolveNextPageUrl(page);
            pageNum++;
        }

        context.close();
        log.info("Scraping finished. Total active listings collected: {}", all.size());
        return all;
    }

    // -------------------------------------------------------------------------
    // DOM extraction
    // -------------------------------------------------------------------------

    /**
     * Evaluates inline JavaScript in the page to pull structured data from every
     * listing card.  Multiple fallback selectors make it resilient to ingatlan.com's
     * occasional markup changes.
     */
    private List<ScrapedListing> extractListings(Page page) {
        // language=JavaScript
        String js = """
                (() => {
                    const BASE    = 'https://ingatlan.com';
                    const results = [];

                    // Cascade through selectors from most-specific to most-generic
                    const CARD_SELECTORS = [
                        'div.listing[data-id]',
                        'article.listing[data-id]',
                        '[data-id]',
                        '.listing-card',
                        '.card--listing'
                    ];

                    let cards = [];
                    for (const sel of CARD_SELECTORS) {
                        cards = Array.from(document.querySelectorAll(sel));
                        if (cards.length > 0) break;
                    }

                    for (const card of cards) {
                        // 1 – Unique listing ID
                        const id = card.getAttribute('data-id')
                                || card.getAttribute('data-listing-id')
                                || card.id
                                || '';
                        if (!id) continue;

                        // 2 – Listing href
                        const anchor = card.querySelector('a.listing__link, a[href*="/"], a');
                        let href = anchor ? (anchor.getAttribute('href') || '') : '';
                        if (href && !href.startsWith('http')) href = BASE + href;

                        // 3 – Price string (raw, as shown on the card)
                        const priceEl = card.querySelector(
                            '.price, .listing-price, [class*="price"], .listing__price');
                        const price = priceEl ? priceEl.textContent.trim() : '';

                        // 4 – Location / address
                        const locEl = card.querySelector(
                            '.listing__address, .listing-address, [class*="address"], .listing__location');
                        const location = locEl ? locEl.textContent.trim() : '';

                        // 5 – Floor area (size)
                        let size = '';
                        const areaEl = card.querySelector(
                            '.listing__area, [class*="area"], .area-size, [data-area]');
                        if (areaEl) {
                            size = areaEl.textContent.trim();
                        } else {
                            const details = card.querySelectorAll(
                                '.listing-detail, .listing__detail, [class*="detail"] span, .listing-params span');
                            for (const d of details) {
                                const t = d.textContent.trim();
                                if (t.includes('m²') || t.includes('m2')) { size = t; break; }
                            }
                        }

                        // 6 – Coordinates (lat,lng) from data attributes
                        let lat = card.getAttribute('data-lat') || card.getAttribute('data-latitude') || '';
                        let lng = card.getAttribute('data-lng') || card.getAttribute('data-longitude') || '';
                        if (!lat) {
                            const mapEl = card.querySelector('[data-lat], [data-latitude]');
                            if (mapEl) {
                                lat = mapEl.getAttribute('data-lat') || mapEl.getAttribute('data-latitude') || '';
                                lng = mapEl.getAttribute('data-lng') || mapEl.getAttribute('data-longitude') || '';
                            }
                        }
                        const coordinates = (lat && lng) ? `${lat},${lng}` : '';

                        // 7 – Thumbnail URL (prefer lazy-load data-src over src)
                        let imageUrl = '';
                        const imgEl = card.querySelector(
                            'img.listing__image, img.listing-image, picture img, img[data-src], img[src]');
                        if (imgEl) {
                            imageUrl = imgEl.getAttribute('data-src')
                                    || imgEl.getAttribute('data-lazy-src')
                                    || imgEl.getAttribute('src')
                                    || '';
                            if (imageUrl && !imageUrl.startsWith('http')) imageUrl = BASE + imageUrl;
                        }

                        results.push({ id, href, price, location, size, coordinates, imageUrl });
                    }

                    return results;
                })()
                """;

        Object raw = page.evaluate(js);

        List<ScrapedListing> listings = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    String id = str(map, "id");
                    if (!id.isBlank()) {
                        listings.add(new ScrapedListing(
                                id,
                                str(map, "href"),
                                str(map, "price"),
                                str(map, "location"),
                                str(map, "size"),
                                str(map, "coordinates"),
                                str(map, "imageUrl")));
                    }
                }
            }
        }

        return listings;
    }

    // -------------------------------------------------------------------------
    // Pagination
    // -------------------------------------------------------------------------

    /** Returns the URL of the next result page, or {@code null} when there are none. */
    private String resolveNextPageUrl(Page page) {
        try {
            ElementHandle nextAnchor = page.querySelector(
                    "a[rel='next'], .pagination__next a, .pager__next a, " +
                    "a.pagination-next, [class*='next-page'] a, li.next a");

            if (nextAnchor != null) {
                String href = nextAnchor.getAttribute("href");
                if (href != null && !href.isBlank()) {
                    return href.startsWith("http") ? href : BASE_URL + href;
                }
            }
        } catch (PlaywrightException e) {
            log.debug("Could not resolve next-page link: {}", e.getMessage());
        }
        return null;
    }

    /**
     * Waits for the listing grid to appear.  Returns {@code false} and logs a warning
     * when the selector is not found within the timeout (end of results, CAPTCHA, etc.).
     */
    private boolean waitForListings(Page page, int pageNum) {
        try {
            page.waitForSelector(".listing-card, article.listing, [data-id]",
                    new Page.WaitForSelectorOptions().setTimeout(20_000));
            return true;
        } catch (PlaywrightException pe) {
            log.warn("Listing selector not found on page {} – stopping pagination. ({})",
                    pageNum, pe.getMessage());
            return false;
        }
    }

    // -------------------------------------------------------------------------
    // Utilities
    // -------------------------------------------------------------------------

    private static String str(Map<?, ?> map, String key) {
        Object v = map.get(key);
        return v != null ? v.toString().trim() : "";
    }

    @Override
    public void close() {
        browser.close();
        playwright.close();
        log.info("Browser and Playwright runtime closed.");
    }
}

