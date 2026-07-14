package dev.attilatorok.radar.scraper.scraping;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.microsoft.playwright.options.WaitUntilState;
import dev.attilatorok.radar.scraper.config.AppConfig;
import dev.attilatorok.radar.scraper.model.ScrapedListing;
import lombok.extern.slf4j.Slf4j;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
/**
 * Drives a headless Chromium browser via Playwright to extract property listings
 * from ingatlan.com.
 */
@Slf4j
public class PlaywrightScraper implements AutoCloseable {
    private static final String BASE_URL = "https://ingatlan.com";
    private static final int LISTING_WAIT_MS  = 30_000;
    private static final int COOKIE_SETTLE_MS = 2_000;
    // ICOM Consent Manager (ingatlan.com's own CMP, NOT Didomi).
    // The banner loads async from iccm.ingatlancdn.com with data-blocking-mode=1
    // so page content is fully hidden until accepted.
    // NOTE: <script id="IcomConsentManager" data-id="..."> is in the page head,
    // so bare [data-id] selectors would match it – restrict listing selectors to div/article.
    private static final String[] ICOM_CONSENT_SELECTORS = {
        "#iccm-btn-accept-all",
        "#iccm-accept",
        "#iccm-accept-button",
        ".iccm-btn-accept",
        "[data-iccm-action='accept-all']",
        "[data-iccm-action='accept']",
        "button:has-text('Elfogadom az összeset')",
        "button:has-text('Mindet elfogadom')",
        "button:has-text('Elfogadom')",
        "button:has-text('Elfogad')",
        "button:has-text('Megértettem')",
        "button:has-text('Rendben')",
        "button:has-text('Accept all')",
        "button:has-text('Accept')",
    };
    private static final String LISTING_WAIT_SELECTOR =
        // ingatlan.com actual structure: <a class="listing-card" data-listing-id="..." data-testid="listing-card">
        "a.listing-card" +
        ", [data-testid='listing-card']" +
        ", div.listing-card" +
        ", article.listing-card" +
        ", [class*='listing-card']:not(script):not(style)";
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
    public List<ScrapedListing> scrapeAllPages(Set<String> discardedIds) {
        List<ScrapedListing> all = new ArrayList<>();
        BrowserContext context = browser.newContext(
                new Browser.NewContextOptions()
                        .setUserAgent(
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                                "AppleWebKit/537.36 (KHTML, like Gecko) " +
                                "Chrome/126.0.0.0 Safari/537.36")
                        .setViewportSize(1440, 900)
                        .setLocale("hu-HU")
                        .setTimezoneId("Europe/Budapest"));
        Page page = context.newPage();
        page.route("**/*.{png,jpg,jpeg,gif,webp,svg,woff,woff2,ttf,eot,otf}", Route::abort);
        String currentUrl = config.getFilterUrl();
        log.info("Starting at: {}", currentUrl);
        page.navigate(currentUrl, new Page.NavigateOptions()
                .setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
        acceptCookiesIfNeeded(page);
        int pageNum = 1;
        while (currentUrl != null && pageNum <= config.getMaxPages()) {
            if (pageNum > 1) {
                log.info("Scraping page {}: {}", pageNum, currentUrl);
                page.navigate(currentUrl, new Page.NavigateOptions()
                        .setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
            } else {
                log.info("Scraping page 1 (already loaded).");
            }
            log.debug("Page title: '{}' | URL: {}", page.title(), page.url());
            if (!waitForListings(page, pageNum)) {
                break;
            }
            try {
                page.waitForLoadState(LoadState.NETWORKIDLE,
                        new Page.WaitForLoadStateOptions().setTimeout(10_000));
            } catch (PlaywrightException ignored) {}
            List<ScrapedListing> pageListings = extractListings(page);
            List<ScrapedListing> activeListings = pageListings.stream()
                    .filter(l -> !discardedIds.contains(l.id()))
                    .toList();
            int filteredOut = pageListings.size() - activeListings.size();
            if (filteredOut > 0) {
                log.debug("Page {} - skipped {} discarded listing(s).", pageNum, filteredOut);
            }
            log.info("Page {} - {} listing(s) extracted, {} active after filtering.",
                    pageNum, pageListings.size(), activeListings.size());
            all.addAll(activeListings);
            currentUrl = resolveNextPageUrl(page);
            pageNum++;
        }
        context.close();
        log.info("=== Scraping finished: {} page(s) processed, {} active listing(s) collected ===",
                pageNum - 1, all.size());
        return all;
    }
    private void acceptCookiesIfNeeded(Page page) {
        // ICOM banner loads asynchronously – wait for each candidate before trying the next.
        for (String sel : ICOM_CONSENT_SELECTORS) {
            try {
                page.waitForSelector(sel, new Page.WaitForSelectorOptions()
                        .setTimeout(LISTING_WAIT_MS / 3) // 10 s per candidate
                        .setState(WaitForSelectorState.VISIBLE));
                log.info("ICOM consent found via '{}' – clicking.", sel);
                page.locator(sel).first().click();
                page.waitForTimeout(COOKIE_SETTLE_MS);
                return;
            } catch (PlaywrightException ignored) {
                // Not found within timeout – try next selector
            }
        }
        log.debug("No consent banner detected – continuing.");
    }
    private List<ScrapedListing> extractListings(Page page) {
        String js = "(() => {" +
            "const BASE = 'https://ingatlan.com';" +
            "const results = [];" +
            "const CARD_SELECTORS = [" +
            "    'div[data-id].listing'," +
            "    'article[data-id]'," +
            "    'div[data-id].listing-card'," +
            "    '.listing-card'," +
            "    '.property-card'," +
            "    '[class*=\"ListingCard\"]'," +
            "    '[class*=\"listing-card\"]'," +
            "    'article.listing'" +
            "];" +
            "let cards = [];" +
            "for (const sel of CARD_SELECTORS) {" +
            "    const found = Array.from(document.querySelectorAll(sel)).filter(el => {" +
            "        const tag = el.tagName.toLowerCase();" +
            "        if (['nav','header','footer','script','style'].includes(tag)) return false;" +
            "        return el.innerText && el.innerText.trim().length > 10;" +
            "    });" +
            "    if (found.length > 0) { cards = found; break; }" +
            "}" +
            "if (cards.length === 0) {" +
            // Strategy B: find listing cards by their URL pattern /NNNNNNNN/
            "    const seen = new Set();" +
            "    Array.from(document.querySelectorAll('a[href]'))" +
            "      .filter(a => /^\\/\\d{6,9}(\\/|$)/.test(a.getAttribute('href')))" +
            "      .forEach(a => { const c = a.closest('div,article,li,section'); if(c && !seen.has(c)){seen.add(c);cards.push(c);} });" +
            "}" +
            "if (cards.length === 0) {" +
            "    const allHrefs = Array.from(document.querySelectorAll('a[href]')).map(a=>a.getAttribute('href')).slice(0,30);" +
            "    return { debug: true," +
            "             bodySnippet: document.body.innerHTML.substring(0, 4000)," +
            "             allHrefs: allHrefs };" +
            "}" +
            "for (const card of cards) {" +
            // ID: data-listing-id (ingatlan.com) or data-id or parsed from URL
            "    let id = card.getAttribute('data-listing-id') || card.getAttribute('data-id') || '';" +
            "    if (!id) { const m = (card.getAttribute('href')||'').match(/\\/(\\d{6,9})(\\/|$)/); if(m) id=m[1]; }" +
            "    if (!id) { const a = card.querySelector('a[href]'); const m2 = a?(a.getAttribute('href')||'').match(/\\/(\\d{6,9})(\\/|$)/):null; if(m2) id=m2[1]; }" +
            "    if (!id) continue;" +
            // URL: card itself may be the <a>, otherwise find first child anchor
            "    let href = card.tagName.toLowerCase()==='a' ? (card.getAttribute('href')||'') : (card.querySelector('a[href*=\"/\"]') ? card.querySelector('a[href*=\"/\"]').getAttribute('href') : '');" +
            "    if (href && !href.startsWith('http')) href = BASE + href;" +
            "    const priceEl = card.querySelector('.fw-bold.fs-5.text-onyx, .listing-card-price, .price--main');" +
            "    const price = priceEl ? priceEl.textContent.trim() : '';" +
            "    const locEl = card.querySelector('span.d-block.fs-7.text-gray-900, .listing-card-address, [class*=\"address\"]');" +
            "    const location = locEl ? locEl.textContent.trim() : '';" +
            // Helper: find label text in fs-7 text-gray-400 spans, return next sibling text
            "    function detail(labelText){" +
            "      const labels=Array.from(card.querySelectorAll('span.fs-7.text-gray-400,span.text-gray-400'));" +
            "      const lbl=labels.find(s=>s.textContent.trim()===labelText);" +
            "      return lbl&&lbl.nextElementSibling?lbl.nextElementSibling.textContent.trim():'';" +
            "    }" +
            "    const size     = detail('Alapterület');" +
            "    const plotArea = detail('Telekterület');" +
            "    const rooms    = detail('Szobák');" +
            "    let imageUrl='';" +
            "    const imgEl=card.querySelector('img.listing-card-image,picture img,img[src]');" +
            "    if(imgEl){imageUrl=imgEl.getAttribute('src')||imgEl.getAttribute('data-src')||'';if(imageUrl&&!imageUrl.startsWith('http'))imageUrl=BASE+imageUrl;}" +
            "    results.push({id,href,price,location,size,plotArea,rooms,coordinates:'',imageUrl});" +
            "}" +
            "return results;" +
            "})()";
        Object raw = page.evaluate(js);
        if (raw instanceof Map<?, ?> debugMap && Boolean.TRUE.equals(debugMap.get("debug"))) {
            log.warn("No listing cards found on this page.");
            Object hrefs = debugMap.get("allHrefs");
            if (hrefs instanceof List<?> list && !list.isEmpty()) {
                log.warn("All <a href> on page:");
                list.forEach(h -> log.warn("  {}", h));
            }
            log.warn("Body snippet:\n{}", debugMap.get("bodySnippet"));
            saveScreenshot(page, "scraper-debug");
            return List.of();
        }
        List<ScrapedListing> listings = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    String id = str(map, "id");
                    if (!id.isBlank()) {
                        ScrapedListing listing = new ScrapedListing(
                                id,
                                str(map, "href"),
                                str(map, "price"),
                                str(map, "location"),
                                str(map, "size"),
                                str(map, "plotArea"),
                                str(map, "rooms"),
                                str(map, "coordinates"),
                                str(map, "imageUrl"));
                        log.debug("  Scraped #{}: {} | {} | {} | plot:{} | rooms:{}",
                                id, listing.location(), listing.price(), listing.size(),
                                listing.plotArea(), listing.rooms());
                        listings.add(listing);
                    }
                }
            }
        }
        return listings;
    }
    private String resolveNextPageUrl(Page page) {
        try {
            // ingatlan.com pagination: <a aria-label="Következő oldal" href="...?page=N">
            ElementHandle next = page.querySelector(
                    "a[aria-label='Következő oldal']" +
                    ", a[onclick*='paginationNextPageClickEvent']" +
                    ", a[rel='next']" +
                    ", [class*='pagination'] a[class*='next']" +
                    ", .pagination__next a" +
                    ", li.next a");
            if (next != null) {
                String href = next.getAttribute("href");
                if (href != null && !href.isBlank()) {
                    String url = href.startsWith("http") ? href : BASE_URL + href;
                    log.info("Next page found: {}", url);
                    return url;
                }
            }
            log.info("No next page link found – this was the last page.");
        } catch (PlaywrightException e) {
            log.debug("Could not resolve next-page link: {}", e.getMessage());
        }
        return null;
    }
    private boolean waitForListings(Page page, int pageNum) {
        try {
            page.waitForSelector(LISTING_WAIT_SELECTOR,
                    new Page.WaitForSelectorOptions()
                            .setTimeout(LISTING_WAIT_MS)
                            .setState(WaitForSelectorState.ATTACHED));
            return true;
        } catch (PlaywrightException pe) {
            log.warn("No listing elements found on page {} after {}ms.", pageNum, LISTING_WAIT_MS);
            log.warn("  Title : '{}'", page.title());
            log.warn("  URL   : {}", page.url());
            log.warn("  Hint  : cookie banner not dismissed? Bot detection? Wrong filter URL?");
            saveScreenshot(page, "scraper-page" + pageNum + "-timeout");
            return false;
        }
    }
    private void saveScreenshot(Page page, String name) {
        try {
            Path shot = Path.of(name + ".png");
            page.screenshot(new Page.ScreenshotOptions().setPath(shot).setFullPage(true));
            log.warn("Screenshot saved -> {}", shot.toAbsolutePath());
        } catch (Exception e) {
            log.warn("Could not save screenshot '{}': {}", name, e.getMessage());
        }
    }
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
