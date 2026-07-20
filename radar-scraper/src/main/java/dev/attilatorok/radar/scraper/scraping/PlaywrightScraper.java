package dev.attilatorok.radar.scraper.scraping;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.microsoft.playwright.options.WaitUntilState;
import dev.attilatorok.radar.scraper.config.AppConfig;
import dev.attilatorok.radar.scraper.model.ScrapedListing;
import lombok.extern.slf4j.Slf4j;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Drives a Chromium browser via Playwright to extract property listings
 * from ingatlan.com.
 *
 * <h2>Design: one filter URL = one page-1 scrape; pagination only when needed</h2>
 * <p>The scraper checks the "N találat" result count shown on the page.
 * If N ≤ 20 all results fit on page 1 and no pagination is attempted.
 * If N &gt; 20 the scraper clicks the next-page button and collects further pages
 * until all results have been retrieved or no next-page button is found.</p>
 *
 * <h2>City filtering</h2>
 * <p>ingatlan.com sometimes shows additional listings from nearby settlements
 * alongside the primary results.  Each listing card carries a
 * {@code data-listings-page--results-listing-listing-value} JSON attribute
 * that includes the canonical {@code city} field.  The scraper normalises both
 * that city name and the settlement slug from the filter URL (by stripping
 * diacritics and lower-casing) and only keeps listings whose city matches the
 * expected settlement.</p>
 *
 * <h2>Cookie / CAPTCHA handling</h2>
 * <p>The scraper first tries to auto-dismiss the consent banner.  If the page is
 * still challenged (blocked page or consent still visible) it logs a clear
 * message and waits for the user to solve it in the open browser window, then
 * press <b>Enter</b> in the console before it continues.</p>
 *
 * <p>Set {@code scraper.headless=false} (the default) to keep the window visible
 * so manual intervention is possible.  Set it to {@code true} only when you are
 * confident ingatlan.com will not challenge you.</p>
 */
@Slf4j
public class PlaywrightScraper implements AutoCloseable {

    private static final String BASE_URL        = "https://ingatlan.com";
    private static final int    LISTING_WAIT_MS  = 30_000;
    private static final int    COOKIE_SETTLE_MS = 2_000;

    // ── Consent-banner selectors (ICOM + Cookiebot + text fallbacks) ────────────
    private static final String[] CONSENT_SELECTORS = {
        // ICOM (ingatlan.com own CMP)
        "#iccm-btn-accept-all", "#iccm-accept", "#iccm-accept-button",
        ".iccm-btn-accept", "[data-iccm-action='accept-all']", "[data-iccm-action='accept']",
        // Cookiebot
        "#CybotCookiebotDialogBodyLevelButtonLevelOptinAllowAll",
        "#CybotCookiebotDialogBodyButtonAccept",
        "#CybotCookiebotDialogBodyLevelButtonAccept",
        "button[id*='CybotCookiebot'][id*='Allow']",
        "button[id*='CybotCookiebot'][id*='Accept']",
        // Hungarian / English text fallbacks
        "button:has-text('Elfogadom az összeset')", "button:has-text('Mindet elfogadom')",
        "button:has-text('Elfogadom')", "button:has-text('Elfogadok')",
        "button:has-text('Elfogad')",  "button:has-text('Megértettem')",
        "button:has-text('Rendben')",  "button:has-text('Accept all')",
        "button:has-text('Accept')",
    };
    private static final String COMBINED_CONSENT_SELECTOR = String.join(", ", CONSENT_SELECTORS);

    private static final String LISTING_WAIT_SELECTOR =
        "a.listing-card"                                    +
        ", [data-testid='listing-card']"                    +
        ", div.listing-card"                                +
        ", article.listing-card"                            +
        ", [class*='listing-card']:not(script):not(style)";

    // Used ONLY to detect whether more results exist beyond page 1 – never clicked.
    private static final String[] NEXT_PAGE_SELECTORS = {
        "a[aria-label='Következő oldal']",
        "a[onclick*='paginationNextPageClickEvent']",
        "a[rel='next']",
    };

    private final AppConfig  config;
    private final Playwright playwright;
    private final Browser    browser;

    public PlaywrightScraper(AppConfig config) {
        this.config     = config;
        this.playwright = Playwright.create();
        boolean headless = config.isHeadless();
        this.browser    = playwright.chromium().launch(
                new BrowserType.LaunchOptions()
                        .setHeadless(headless)
                        .setArgs(List.of(
                                "--disable-blink-features=AutomationControlled",
                                "--no-sandbox",
                                "--disable-dev-shm-usage"
                        )));
        log.info("Chromium browser launched (headless={}).", headless);
        if (!headless) {
            log.info("Browser window is visible – you can intervene if a CAPTCHA or cookie challenge appears.");
        }
    }

    // ── Public entry point ───────────────────────────────────────────────────────

    /**
     * Scrapes page 1 of every configured filter URL and returns the combined results.
     * Each filter runs in its own fresh {@link BrowserContext}.
     */
    public List<ScrapedListing> scrapeAllPages(Set<String> discardedIds) {
        List<String> filterUrls = config.getFilterUrls();
        if (filterUrls.isEmpty()) {
            log.warn("No filter URL(s) configured – nothing to scrape.");
            return List.of();
        }
        List<ScrapedListing> all = new ArrayList<>();
        for (int i = 0; i < filterUrls.size(); i++) {
            String filterUrl = filterUrls.get(i);
            log.info("── Filter {}/{}: {}", i + 1, filterUrls.size(), filterUrl);
            all.addAll(scrapeFilter(filterUrl, discardedIds));
        }
        log.info("=== Scraping finished: {} active listing(s) across {} filter(s). ===",
                all.size(), filterUrls.size());
        return all;
    }

    // ── Single-filter scrape (with optional pagination) ─────────────────────────

    private List<ScrapedListing> scrapeFilter(String filterUrl, Set<String> discardedIds) {
        BrowserContext context = buildContext();
        Page page = buildPage(context);
        try {
            log.info("Navigating: {}", filterUrl);
            page.navigate(filterUrl,
                    new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));

            // ── Step 1: try automatic cookie/consent dismissal ───────────────────
            acceptCookiesIfNeeded(page);

            // ── Step 2: if still challenged, ask user to intervene ───────────────
            if (isBlockedPage(page) || isConsentStillVisible(page)) {
                if (config.isHeadless()) {
                    log.warn("⚠ Page is challenged (bot-detection / consent) and browser is headless – skipping.");
                    log.warn("  Set scraper.headless=false to allow manual intervention.");
                    log.warn("  URL: {}", filterUrl);
                    saveScreenshot(page, "scraper-blocked");
                    return List.of();
                }
                waitForUserToClearChallenge(page, filterUrl);
            }

            // ── Step 3: guard against a page that is still broken after user action
            if (isBlockedPage(page)) {
                log.warn("⚠ Page still appears blocked after user interaction – skipping this filter.");
                log.warn("  URL: {}", filterUrl);
                saveScreenshot(page, "scraper-still-blocked");
                return List.of();
            }

            if (!waitForListings(page, filterUrl)) {
                return List.of();
            }

            try {
                page.waitForLoadState(LoadState.NETWORKIDLE,
                        new Page.WaitForLoadStateOptions().setTimeout(10_000));
            } catch (PlaywrightException ignored) {}

            // ── Extract settlement slug for city-based filtering ─────────────────
            String settlementSlug = extractSettlementSlug(filterUrl);
            log.debug("  Settlement slug for city filter: '{}'", settlementSlug);

            // ── Check total result count to decide on pagination ─────────────────
            int totalCount = extractResultCount(page);
            log.info("  Total results reported by page: {}", totalCount > 0 ? totalCount : "unknown");

            List<ScrapedListing> allListings = new ArrayList<>(extractListings(page, settlementSlug));
            log.info("  Page 1: {} listing(s) extracted (after city filter).", allListings.size());

            // ── Paginate only when the reported count exceeds one page (20) ───────
            if (totalCount > 20) {
                int pageNum = 2;
                while (hasNextPageButton(page)) {
                    log.info("  {} results total – navigating to page {}.", totalCount, pageNum);
                    if (!navigateToNextPage(page, filterUrl)) break;
                    if (!waitForListings(page, filterUrl)) break;
                    try {
                        page.waitForLoadState(LoadState.NETWORKIDLE,
                                new Page.WaitForLoadStateOptions().setTimeout(10_000));
                    } catch (PlaywrightException ignored) {}
                    List<ScrapedListing> pageListings = extractListings(page, settlementSlug);
                    log.info("  Page {}: {} listing(s) extracted (after city filter).", pageNum, pageListings.size());
                    allListings.addAll(pageListings);
                    pageNum++;
                }
            } else if (totalCount > 0) {
                log.debug("  {} results ≤ 20 – no pagination needed.", totalCount);
            }

            List<ScrapedListing> active = allListings.stream()
                    .filter(l -> !discardedIds.contains(l.id()))
                    .toList();

            int skipped = allListings.size() - active.size();
            if (skipped > 0) log.debug("  Skipped {} discarded listing(s).", skipped);
            log.info("  → {} total listing(s), {} active.", allListings.size(), active.size());

            return active;
        } finally {
            context.close();
        }
    }

    /**
     * Extracts the settlement slug (ASCII-normalised settlement name) from the
     * filter URL.  The URL is expected to end with the settlement slug appended
     * after a {@code +} separator, e.g.:
     * {@code https://ingatlan.com/lista/elado+haz+...+hajduboszormeny}
     */
    private static String extractSettlementSlug(String filterUrl) {
        // Strip query string / fragment
        String path = filterUrl.split("[?#]")[0];
        // The last '+'-separated token is the settlement
        String[] parts = path.split("\\+");
        return parts[parts.length - 1].trim().toLowerCase();
    }

    /**
     * Reads the "N találat" result-count span from the page and returns N.
     * Returns 0 when the count cannot be determined.
     */
    private int extractResultCount(Page page) {
        try {
            Object result = page.evaluate(
                "(() => {" +
                "  const spans = Array.from(document.querySelectorAll('span'));" +
                "  const s = spans.find(el => /^\\s*\\d+\\s+tal.{0,3}lat\\s*$/i.test(el.textContent));" +
                "  if (!s) return 0;" +
                "  const m = s.textContent.trim().match(/^(\\d+)/);" +
                "  return m ? parseInt(m[1], 10) : 0;" +
                "})()");
            if (result instanceof Number n) return n.intValue();
        } catch (PlaywrightException ignored) {}
        return 0;
    }

    /** Returns {@code true} if a next-page link is currently present in the DOM. */
    private boolean hasNextPageButton(Page page) {
        for (String sel : NEXT_PAGE_SELECTORS) {
            try {
                if (page.querySelector(sel) != null) return true;
            } catch (PlaywrightException ignored) {}
        }
        return false;
    }

    /**
     * Clicks the next-page button and waits for the page to load.
     * Returns {@code true} on success, {@code false} if no button was found or the
     * click failed.
     */
    private boolean navigateToNextPage(Page page, String filterUrl) {
        for (String sel : NEXT_PAGE_SELECTORS) {
            try {
                ElementHandle btn = page.querySelector(sel);
                if (btn != null && Boolean.TRUE.equals(btn.isVisible())) {
                    log.debug("  Clicking next-page button: {}", sel);
                    btn.click();
                    page.waitForLoadState(LoadState.DOMCONTENTLOADED,
                            new Page.WaitForLoadStateOptions().setTimeout(30_000));
                    return true;
                }
            } catch (PlaywrightException ignored) {}
        }
        log.warn("  Next-page button not found for: {}", filterUrl);
        return false;
    }

    /** Returns {@code true} if any consent-banner element is still visible on screen. */
    private boolean isConsentStillVisible(Page page) {
        try {
            ElementHandle el = page.querySelector(COMBINED_CONSENT_SELECTOR);
            return el != null && Boolean.TRUE.equals(el.isVisible());
        } catch (PlaywrightException ignored) {
            return false;
        }
    }

    /**
     * Pauses the scraper and asks the user to resolve the challenge in the browser window.
     * Logs prominent instructions to both the log file and stdout, then blocks on stdin
     * until the user presses Enter.  After Enter is pressed the scraper continues with
     * whatever page is currently open (it assumes the user navigated / solved the challenge).
     */
    private void waitForUserToClearChallenge(Page page, String filterUrl) {
        saveScreenshot(page, "scraper-challenge");
        String line = "═".repeat(65);
        log.warn("╔{}╗", line);
        log.warn("║  ⚠  MANUAL INTERVENTION REQUIRED                                ║");
        log.warn("║                                                                   ║");
        log.warn("║  ingatlan.com is showing a cookie consent / CAPTCHA challenge.   ║");
        log.warn("║  The browser window should be visible on your screen.            ║");
        log.warn("║                                                                   ║");
        log.warn("║  Please:                                                          ║");
        log.warn("║    1. Switch to the browser window.                               ║");
        log.warn("║    2. Solve the challenge (accept cookies / complete CAPTCHA).    ║");
        log.warn("║    3. Wait until the listing page is fully loaded.                ║");
        log.warn("║    4. Come back here and press  ENTER  to continue scraping.      ║");
        log.warn("║                                                                   ║");
        log.warn("║  Current URL: {}  ║", filterUrl);
        log.warn("╚{}╝", line);

        // Also print directly to stdout so it is always visible in the console
        // even if the log appender goes only to a file.
        System.out.println();
        System.out.println("╔" + line + "╗");
        System.out.println("║  ⚠  MANUAL INTERVENTION REQUIRED – see instructions above        ║");
        System.out.println("║  Solve the challenge in the browser, then press ENTER here.       ║");
        System.out.println("╚" + line + "╝");
        System.out.print(">>> Press ENTER when ready: ");
        System.out.flush();

        try {
            new BufferedReader(new InputStreamReader(System.in)).readLine();
        } catch (Exception e) {
            log.warn("Could not read from stdin ({}). Waiting 30 s instead.", e.getMessage());
            try { Thread.sleep(30_000); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
        }

        log.info("User confirmed – continuing scrape for: {}", filterUrl);
        // Give the page a moment to settle after any navigation the user may have done.
        try { page.waitForLoadState(LoadState.DOMCONTENTLOADED,
                new Page.WaitForLoadStateOptions().setTimeout(15_000)); }
        catch (PlaywrightException ignored) {}
    }

    // ── Browser / context helpers ────────────────────────────────────────────────

    private BrowserContext buildContext() {
        BrowserContext ctx = browser.newContext(
                new Browser.NewContextOptions()
                        .setUserAgent(
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                                "AppleWebKit/537.36 (KHTML, like Gecko) " +
                                "Chrome/137.0.0.0 Safari/537.36")
                        .setViewportSize(1440, 900)
                        .setLocale("hu-HU")
                        .setTimezoneId("Europe/Budapest"));
        ctx.addInitScript("""
                Object.defineProperty(navigator, 'webdriver', { get: () => undefined });
                Object.defineProperty(navigator, 'plugins', { get: () => [
                    { name: 'Chrome PDF Plugin',  filename: 'internal-pdf-viewer',              description: 'Portable Document Format' },
                    { name: 'Chrome PDF Viewer',  filename: 'mhjfbmdgcfjbbpaeojofohoefgiehjai', description: '' },
                    { name: 'Native Client',      filename: 'internal-nacl-plugin',             description: '' }
                ]});
                Object.defineProperty(navigator, 'languages', { get: () => ['hu-HU', 'hu', 'en-US', 'en'] });
                """);
        return ctx;
    }

    private Page buildPage(BrowserContext context) {
        Page p = context.newPage();
        p.route("**/*.{png,jpg,jpeg,gif,webp,svg,woff,woff2,ttf,eot,otf}", Route::abort);
        return p;
    }

    // ── Consent handling ─────────────────────────────────────────────────────────

    private void acceptCookiesIfNeeded(Page page) {
        try {
            page.waitForSelector(COMBINED_CONSENT_SELECTOR,
                    new Page.WaitForSelectorOptions()
                            .setTimeout(15_000)
                            .setState(WaitForSelectorState.VISIBLE));
            log.info("Consent banner detected – dismissing.");
            page.locator(COMBINED_CONSENT_SELECTOR).first().click();
            page.waitForTimeout(COOKIE_SETTLE_MS);
            log.info("Consent banner dismissed.");
        } catch (PlaywrightException ignored) {
            log.debug("No consent banner within 15 s – continuing.");
        }
    }

    // ── Listing extraction ────────────────────────────────────────────────────────

    /**
     * Extracts all listing cards from the current page and returns only those
     * whose {@code city} (after diacritic-stripping + lower-casing) matches
     * {@code expectedSettlement}.  If {@code expectedSettlement} is blank every
     * listing is returned without city filtering.
     */
    private List<ScrapedListing> extractListings(Page page, String expectedSettlement) {
        String js = "((expectedSettlement) => {" +
            "const BASE = 'https://ingatlan.com';" +
            "const results = [];" +
            "const CARD_SELECTORS = [" +
            "    'div[data-id].listing','article[data-id]','div[data-id].listing-card'," +
            "    '.listing-card','.property-card','[class*=\"ListingCard\"]'," +
            "    '[class*=\"listing-card\"]','article.listing'" +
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
            "    const seen = new Set();" +
            "    Array.from(document.querySelectorAll('a[href]'))" +
            "      .filter(a => /^\\/\\d{6,9}(\\/|$)/.test(a.getAttribute('href')))" +
            "      .forEach(a => { const c = a.closest('div,article,li,section');" +
            "                      if(c && !seen.has(c)){seen.add(c);cards.push(c);} });" +
            "}" +
            "if (cards.length === 0) {" +
            "    return { debug: true," +
            "             bodySnippet: document.body.innerHTML.substring(0, 4000)," +
            "             allHrefs: Array.from(document.querySelectorAll('a[href]')).map(a=>a.getAttribute('href')).slice(0,30) };" +
            "}" +
            // ── City normalisation helper ─────────────────────────────────────
            "function normalizeCity(s) {" +
            "    return s.normalize('NFD').replace(/[\\u0300-\\u036f]/g,'').toLowerCase().replace(/\\s+/g,'');" +
            "}" +
            "const normExpected = normalizeCity(expectedSettlement || '');" +
            "for (const card of cards) {" +
            // ── City filtering via listing JSON attribute ─────────────────────
            "    let cardCity = '';" +
            "    const lvAttr = card.getAttribute('data-listings-page--results-listing-listing-value');" +
            "    if (lvAttr) {" +
            "        try { const lv = JSON.parse(lvAttr); cardCity = lv.city || ''; }" +
            "        catch(e) { /* ignore parse errors */ }" +
            "    }" +
            "    if (normExpected && cardCity) {" +
            "        const normCard = normalizeCity(cardCity);" +
            "        if (normCard !== normExpected) continue;" +
            "    }" +
            "    let id = card.getAttribute('data-listing-id') || card.getAttribute('data-id') || '';" +
            "    if (!id) { const m = (card.getAttribute('href')||'').match(/\\/(\\d{6,9})(\\/|$)/); if(m) id=m[1]; }" +
            "    if (!id) { const a = card.querySelector('a[href]');" +
            "               const m2 = a?(a.getAttribute('href')||'').match(/\\/(\\d{6,9})(\\/|$)/):null;" +
            "               if(m2) id=m2[1]; }" +
            "    if (!id) continue;" +
            "    let href = card.tagName.toLowerCase()==='a'" +
            "        ? (card.getAttribute('href')||'')" +
            "        : (card.querySelector('a[href*=\"/\"]')?card.querySelector('a[href*=\"/\"]').getAttribute('href'):'');" +
            "    if (href && !href.startsWith('http')) href = BASE + href;" +
            "    const priceEl = card.querySelector('.fw-bold.fs-5.text-onyx,.listing-card-price,.price--main');" +
            "    const price = priceEl ? priceEl.textContent.trim() : '';" +
            "    const locEl = card.querySelector('span.d-block.fs-7.text-gray-900,.listing-card-address,[class*=\"address\"]');" +
            "    const location = locEl ? locEl.textContent.trim() : '';" +
            "    function detail(lbl){" +
            "      const spans=Array.from(card.querySelectorAll('span.fs-7.text-gray-400,span.text-gray-400'));" +
            "      const s=spans.find(x=>x.textContent.trim()===lbl);" +
            "      return s&&s.nextElementSibling?s.nextElementSibling.textContent.trim():'';" +
            "    }" +
            "    const size=detail('Alapterület'),plotArea=detail('Telekterület'),rooms=detail('Szobák');" +
            "    let imageUrl='';" +
            "    const imgEl=card.querySelector('img.listing-card-image,picture img,img[src]');" +
            "    if(imgEl){imageUrl=imgEl.getAttribute('src')||imgEl.getAttribute('data-src')||'';" +
            "              if(imageUrl&&!imageUrl.startsWith('http'))imageUrl=BASE+imageUrl;}" +
            "    results.push({id,href,price,location,size,plotArea,rooms,coordinates:'',imageUrl,city:cardCity});" +
            "}" +
            "return results;" +
            "})(arguments[0])";
        Object raw = page.evaluate(js, expectedSettlement == null ? "" : expectedSettlement);
        if (raw instanceof Map<?, ?> debugMap && Boolean.TRUE.equals(debugMap.get("debug"))) {
            log.warn("No listing cards found on this page.");
            Object hrefs = debugMap.get("allHrefs");
            if (hrefs instanceof List<?> list && !list.isEmpty()) {
                log.warn("Sample hrefs:");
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
                        listings.add(new ScrapedListing(
                                id, str(map,"href"), str(map,"price"), str(map,"location"),
                                str(map,"size"), str(map,"plotArea"), str(map,"rooms"),
                                str(map,"coordinates"), str(map,"imageUrl")));
                        log.debug("  #{}: {} | {} | city={}", id, str(map,"location"), str(map,"price"), str(map,"city"));
                    }
                }
            }
        }
        return listings;
    }

    // ── Guards ────────────────────────────────────────────────────────────────────

    private boolean isBlockedPage(Page page) {
        try {
            String title = page.title();
            if (title != null && (title.contains("Nem elérhető oldal")
                    || title.contains("Page not available"))) return true;
            ElementHandle h = page.querySelector("h1.hungarian-text, h1.english-text");
            if (h != null) {
                String text = h.textContent();
                if (text != null && (text.contains("nem tudod elérni")
                        || text.contains("cannot access this page"))) return true;
            }
        } catch (PlaywrightException ignored) {}
        return false;
    }

    private boolean waitForListings(Page page, String filterUrl) {
        try {
            page.waitForSelector(LISTING_WAIT_SELECTOR,
                    new Page.WaitForSelectorOptions()
                            .setTimeout(LISTING_WAIT_MS)
                            .setState(WaitForSelectorState.ATTACHED));
            return true;
        } catch (PlaywrightException pe) {
            log.warn("No listings found after {}ms.", LISTING_WAIT_MS);
            log.warn("  Title : '{}'", page.title());
            log.warn("  URL   : {}", page.url());
            log.warn("  Filter: {}", filterUrl);
            saveScreenshot(page, "scraper-no-listings");
            return false;
        }
    }

    // ── Utilities ─────────────────────────────────────────────────────────────────

    private void saveScreenshot(Page page, String name) {
        try {
            Path shot = Path.of(name + ".png");
            page.screenshot(new Page.ScreenshotOptions().setPath(shot).setFullPage(true));
            log.warn("Screenshot saved → {}", shot.toAbsolutePath());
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
