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
    //
    // Cookiebot (CybotCookiebotDialog) is a *separate* banner that can appear
    // after the page has already loaded – it must be handled before any click.
    //
    // NOTE: <script id="IcomConsentManager" data-id="..."> is in the page head,
    // so bare [data-id] selectors would match it – restrict listing selectors to div/article.
    private static final String[] CONSENT_SELECTORS = {
        // ── ICOM (ingatlan.com CMP) ────────────────────────────────────────────
        "#iccm-btn-accept-all",
        "#iccm-accept",
        "#iccm-accept-button",
        ".iccm-btn-accept",
        "[data-iccm-action='accept-all']",
        "[data-iccm-action='accept']",
        // ── Cookiebot ─────────────────────────────────────────────────────────
        // Standard "Allow all" / accept buttons across Cookiebot versions
        "#CybotCookiebotDialogBodyLevelButtonLevelOptinAllowAll",
        "#CybotCookiebotDialogBodyButtonAccept",
        "#CybotCookiebotDialogBodyLevelButtonAccept",
        "button[id*='CybotCookiebot'][id*='Allow']",
        "button[id*='CybotCookiebot'][id*='Accept']",
        // ── Hungarian / English text fallbacks ────────────────────────────────
        "button:has-text('Elfogadom az összeset')",
        "button:has-text('Mindet elfogadom')",
        "button:has-text('Elfogadom')",
        "button:has-text('Elfogadok')",   // Cookiebot HU accept button
        "button:has-text('Elfogad')",
        "button:has-text('Megértettem')",
        "button:has-text('Rendben')",
        "button:has-text('Accept all')",
        "button:has-text('Accept')",
    };
    /** CSS combined selector built once from {@link #CONSENT_SELECTORS}. */
    private static final String COMBINED_CONSENT_SELECTOR =
            String.join(", ", CONSENT_SELECTORS);
    private static final String LISTING_WAIT_SELECTOR =
        // ingatlan.com actual structure: <a class="listing-card" data-listing-id="..." data-testid="listing-card">
        "a.listing-card" +
        ", [data-testid='listing-card']" +
        ", div.listing-card" +
        ", article.listing-card" +
        ", [class*='listing-card']:not(script):not(style)";
    private static final String[] NEXT_PAGE_SELECTORS = {
        "a[aria-label='Következő oldal']",
        "a[onclick*='paginationNextPageClickEvent']",
        "a[rel='next']",
        "[class*='pagination'] a[class*='next']",
        ".pagination__next a",
        "li.next a",
    };
    private final AppConfig  config;
    private final Playwright playwright;
    private final Browser    browser;
    public PlaywrightScraper(AppConfig config) {
        this.config     = config;
        this.playwright = Playwright.create();
        this.browser    = playwright.chromium().launch(
                new BrowserType.LaunchOptions()
                        .setHeadless(true)
                        .setArgs(List.of(
                                // Remove the Automation-Controlled flag that headless Chrome
                                // exposes to websites via navigator.webdriver and HTTP headers.
                                "--disable-blink-features=AutomationControlled",
                                "--no-sandbox",
                                "--disable-dev-shm-usage"
                        )));
        log.info("Headless Chromium browser launched.");
    }
    public List<ScrapedListing> scrapeAllPages(Set<String> discardedIds) {
        List<ScrapedListing> all = new ArrayList<>();

        // Strip any stale ?page= parameter so we can append ?page=N ourselves.
        String baseUrl = config.getFilterUrl()
                .replaceAll("[?&]page=\\d+", "")
                .replaceAll("[?&]$", "");

        BrowserContext context = buildContext();
        Page page = buildPage(context);

        // Determine the first page to scrape.
        int startPage = Math.max(1, config.getStartPage());
        String firstUrl = pageUrl(baseUrl, startPage);
        log.info("Starting at page {} | URL: {}", startPage, firstUrl);
        page.navigate(firstUrl, new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
        acceptCookiesIfNeeded(page);

        int pageNum = startPage;

        while (pageNum <= config.getMaxPages()) {
            log.info("Scraping page {} | URL: {}", pageNum, page.url());
            log.debug("Page title: '{}'", page.title());

            // ── Bot-detection guard ─────────────────────────────────────────────────
            // If this page is blocked, try once more with a completely fresh session.
            if (isBlockedPage(page)) {
                String retryUrl = pageUrl(baseUrl, pageNum);
                log.warn("Blocked on page {} – retrying with a fresh browser session at: {}",
                        pageNum, retryUrl);
                saveScreenshot(page, "scraper-blocked-page" + pageNum);
                context.close();
                sleepBetweenSessions();
                context = buildContext();
                page    = buildPage(context);
                page.navigate(retryUrl, new Page.NavigateOptions()
                        .setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
                acceptCookiesIfNeeded(page);
                if (isBlockedPage(page)) {
                    log.warn("Fresh session also blocked on page {} – stopping.", pageNum);
                    saveScreenshot(page, "scraper-blocked-retry-page" + pageNum);
                    break;
                }
                log.info("Fresh session unblocked page {} ✓", pageNum);
            }

            // ── Wait for listings ───────────────────────────────────────────────────
            if (!waitForListings(page, pageNum)) break;

            try {
                page.waitForLoadState(LoadState.NETWORKIDLE,
                        new Page.WaitForLoadStateOptions().setTimeout(10_000));
            } catch (PlaywrightException ignored) {}

            // ── Extract & collect ───────────────────────────────────────────────────
            List<ScrapedListing> pageListings = extractListings(page);
            List<ScrapedListing> activeListings = pageListings.stream()
                    .filter(l -> !discardedIds.contains(l.id()))
                    .toList();
            int filteredOut = pageListings.size() - activeListings.size();
            if (filteredOut > 0) {
                log.debug("Page {} – skipped {} discarded listing(s).", pageNum, filteredOut);
            }
            log.info("Page {} – {} listing(s) extracted, {} active after filtering.",
                    pageNum, pageListings.size(), activeListings.size());
            all.addAll(activeListings);

            if (pageNum >= config.getMaxPages()) break;

            // ── Navigate to next page ───────────────────────────────────────────────
            // First, check whether a "next page" button exists at all.
            // resolveNextPageUrl() does a plain querySelector – no waiting, no clicking.
            String nextUrl = resolveNextPageUrl(page);
            if (nextUrl == null) {
                log.info("No next-page link on page {} – this was the last page.", pageNum);
                break;
            }

            // Try the preferred click-based approach (carries correct Referer header).
            boolean clickOk = clickNextPage(page, pageNum);

            if (clickOk && !isBlockedPage(page)) {
                // Happy path: same session, continue to the next iteration normally.
                pageNum++;
            } else {
                // Click timed out OR the server served the blocked page after navigation.
                // Fall back to a fresh browser session that navigates directly to the
                // next-page URL (appears to the server as a cold first visit).
                pageNum++;
                String freshUrl = nextUrl; // URL resolved before the (failed) click
                log.warn("Click-based navigation to page {} failed – opening fresh session at: {}",
                        pageNum, freshUrl);
                context.close();
                sleepBetweenSessions();
                context = buildContext();
                page    = buildPage(context);
                log.info("Fresh session: navigating to page {}: {}", pageNum, freshUrl);
                page.navigate(freshUrl, new Page.NavigateOptions()
                        .setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
                acceptCookiesIfNeeded(page);
                // isBlockedPage will be checked at the top of the next iteration.
            }
        }

        context.close();
        log.info("=== Scraping finished: {} page(s) processed, {} active listing(s) collected ===",
                pageNum - 1, all.size());
        return all;
    }

    /** Returns the URL for a given page number (page 1 = base URL without parameter). */
    private static String pageUrl(String baseUrl, int pageNum) {
        return pageNum <= 1 ? baseUrl : baseUrl + "?page=" + pageNum;
    }

    /** Sleeps 3–5 seconds between fresh sessions so consecutive requests look less robotic. */
    private static void sleepBetweenSessions() {
        try { Thread.sleep(3000 + (long)(Math.random() * 2000)); }
        catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }
    /**
     * Creates a new {@link BrowserContext} with the full anti-detection configuration
     * (user-agent, init script, locale, timezone).  Each call produces an entirely
     * independent session – no shared cookies or storage with any previous context.
     */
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
                // Hide the webdriver flag (main detection vector).
                Object.defineProperty(navigator, 'webdriver', { get: () => undefined });
                // Add a plausible plugin list (headless Chrome has none by default).
                Object.defineProperty(navigator, 'plugins', { get: () => [
                    { name: 'Chrome PDF Plugin',  filename: 'internal-pdf-viewer',           description: 'Portable Document Format' },
                    { name: 'Chrome PDF Viewer',  filename: 'mhjfbmdgcfjbbpaeojofohoefgiehjai', description: '' },
                    { name: 'Native Client',      filename: 'internal-nacl-plugin',          description: '' }
                ]});
                // Languages consistent with the locale we set.
                Object.defineProperty(navigator, 'languages', { get: () => ['hu-HU', 'hu', 'en-US', 'en'] });
                """);
        return ctx;
    }
    /** Creates a new {@link Page} inside the given context with resource-blocking enabled. */
    private Page buildPage(BrowserContext context) {
        Page p = context.newPage();
        p.route("**/*.{png,jpg,jpeg,gif,webp,svg,woff,woff2,ttf,eot,otf}", Route::abort);
        return p;
    }
    private void acceptCookiesIfNeeded(Page page) {
        // Wait up to 15 s for ANY known consent button to become visible,
        // using a single combined CSS selector instead of N sequential waits.
        // Old approach: 14 selectors × 10 s each = up to 140 s before giving up.
        // New approach: one wait, 15 s max, regardless of how many selectors.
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
            log.debug("No consent banner appeared within 15 s – continuing.");
        }
    }
    /**
     * Fast, zero-timeout banner check to call before any click action.
     * Uses {@code querySelector} (no waiting) so it adds no delay when no
     * banner is present.  Handles banners (e.g. Cookiebot) that appear
     * asynchronously <em>after</em> the initial page load.
     */
    private void dismissAnyBannerQuick(Page page) {
        for (String sel : CONSENT_SELECTORS) {
            try {
                ElementHandle btn = page.querySelector(sel);
                if (btn != null && Boolean.TRUE.equals(btn.isVisible())) {
                    log.info("Late consent banner present (matched '{}') – dismissing before click.", sel);
                    btn.click();
                    page.waitForTimeout(COOKIE_SETTLE_MS);
                    return;
                }
            } catch (PlaywrightException ignored) {}
        }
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
        for (String sel : NEXT_PAGE_SELECTORS) {
            try {
                ElementHandle next = page.querySelector(sel);
                if (next != null) {
                    String href = next.getAttribute("href");
                    if (href != null && !href.isBlank()) {
                        return href.startsWith("http") ? href : BASE_URL + href;
                    }
                }
            } catch (PlaywrightException ignored) {}
        }
        return null;
    }
    /**
     * Clicks the "Következő oldal" (Next page) pagination button and waits for
     * the browser to finish loading the next page.  Using a real click keeps the
     * Referer header intact and prevents the bot-detection block that fires on
     * a plain {@code page.navigate(url)} call.
     *
     * @return {@code true} if the next page was reached successfully,
     *         {@code false} if no next-page link was found or navigation failed.
     */
    private boolean clickNextPage(Page page, int currentPageNum) {
        ElementHandle nextLink = null;
        for (String sel : NEXT_PAGE_SELECTORS) {
            try {
                nextLink = page.querySelector(sel);
                if (nextLink != null) break;
            } catch (PlaywrightException ignored) {}
        }
        if (nextLink == null) {
            log.info("No next-page link found – page {} was the last page.", currentPageNum);
            return false;
        }
        try {
            // Scroll the button into view to mimic real user behaviour.
            nextLink.scrollIntoViewIfNeeded();
            // Human-like pause: 3–6 s (simulate reading the current page).
            long pause = 3000L + (long) (Math.random() * 3000);
            log.debug("Waiting {}ms before clicking next-page link.", pause);
            page.waitForTimeout(pause);
            // Dismiss any consent banner (e.g. Cookiebot) that appeared after
            // page load – if left open it intercepts the click and causes a timeout.
            dismissAnyBannerQuick(page);
            // Simulate realistic mouse movement: hover over the button before clicking.
            // A direct click with no prior movement is a bot signal.
            try {
                // Scroll down slightly as a human would while looking for the next-page button.
                page.mouse().wheel(0, 80 + (long)(Math.random() * 120));
                page.waitForTimeout(200 + (long)(Math.random() * 300));
                // Move the cursor near the next-page link via JS-derived position.
                Object centreObj = nextLink.evaluate(
                        "el => { const r = el.getBoundingClientRect();" +
                        " return { x: r.left + r.width * 0.5, y: r.top + r.height * 0.5 }; }");
                if (centreObj instanceof Map<?,?> c) {
                    double cx = ((Number) c.get("x")).doubleValue();
                    double cy = ((Number) c.get("y")).doubleValue();
                    // Approach the button from a slightly random angle.
                    page.mouse().move(cx - 30 - Math.random() * 20, cy + (Math.random() - 0.5) * 15);
                    page.waitForTimeout(80 + (long)(Math.random() * 120));
                    page.mouse().move(cx + (Math.random() - 0.5) * 8, cy + (Math.random() - 0.5) * 4);
                    page.waitForTimeout(60 + (long)(Math.random() * 80));
                }
            } catch (PlaywrightException ignored) { /* non-critical */ }
            // Click and wait for navigation in one atomic operation so Playwright
            // can associate the click event with the resulting navigation.
            final ElementHandle linkToClick = nextLink;
            page.waitForNavigation(
                    new Page.WaitForNavigationOptions()
                            .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
                            .setTimeout(30_000),
                    linkToClick::click);
            log.info("Navigated to page {} via next-page click | URL: {}",
                    currentPageNum + 1, page.url());
            return true;
        } catch (PlaywrightException e) {
            log.warn("Failed to click next-page link from page {}: {}", currentPageNum, e.getMessage());
            saveScreenshot(page, "scraper-nextpage-fail-page" + currentPageNum);
            return false;
        }
    }
    /**
     * Returns {@code true} when ingatlan.com has served the bot-detection
     * "access blocked" page instead of the real listing page.
     */
    private boolean isBlockedPage(Page page) {
        try {
            String title = page.title();
            if (title != null && (title.contains("Nem elérhető oldal")
                    || title.contains("Page not available"))) {
                return true;
            }
            // Secondary check: the blocked page always contains this heading text.
            ElementHandle heading = page.querySelector("h1.hungarian-text, h1.english-text");
            if (heading != null) {
                String text = heading.textContent();
                if (text != null && (text.contains("nem tudod elérni")
                        || text.contains("cannot access this page"))) {
                    return true;
                }
            }
        } catch (PlaywrightException ignored) {}
        return false;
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
