package dev.attilatorok.radar.scraper.scraping;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.ViewportSize;
import com.microsoft.playwright.options.WaitUntilState;
import dev.attilatorok.radar.scraper.config.AppConfig;
import dev.attilatorok.radar.scraper.model.ScrapedListing;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Drives a Chromium browser via Playwright to extract property listings
 * from ingatlan.com.
 *
 * <h2>Design: one filter URL per settlement, user-driven pagination</h2>
 * <p>ingatlan.com's CDN blocks automated pagination ({@code ?page=N}), so the search
 * is split into smaller filter URLs – one per settlement.  The scraper never navigates
 * to further pages itself.  After each scrape it shows a dialog (or a console prompt
 * when no display is available) where the user can move to the next page in the
 * browser and choose <i>Scrape this page</i>, go to the <i>Next search</i>, or
 * <i>Stop</i>.  Listings are de-duplicated by id within a filter.</p>
 *
 * <p>When a settlement has fewer results than a page, ingatlan.com fills the rest with
 * listings from nearby settlements ("… környékén").  Those cards are excluded.</p>
 *
 * <h2>Cookie / CAPTCHA handling</h2>
 * <p>The installed Google Chrome is used with a profile that is kept between runs, so
 * the consent banner and Cloudflare's "are you human" check rarely reappear.  The
 * scraper first tries to accept the banner automatically; if the page is still
 * challenged (Cloudflare check, blocked page or consent still visible) it shows a dialog
 * and waits until the user has dealt with it in the browser and pressed <i>Continue</i>.</p>
 *
 * <p>Set {@code scraper.headless=false} (the default) to keep the window visible
 * so manual intervention is possible.  Set it to {@code true} only when you are
 * confident ingatlan.com will not challenge you.</p>
 */
@Slf4j
public class PlaywrightScraper implements AutoCloseable {

    private static final String BASE_URL          = "https://ingatlan.com";
    private static final int    LISTING_WAIT_MS   = 30_000;
    private static final int    COOKIE_SETTLE_MS  = 2_000;
    private static final int    CONSENT_WAIT_MS   = 15_000;
    private static final String CONSENT_COOKIE    = "CookieConsent";

    // ── Consent banner (Cookiebot + ICOM) ────────────────────────────────────────
    // Id/attribute-based, safe for visibility checks: they only exist inside the banner.
    private static final String[] CONSENT_BUTTON_SELECTORS = {
        "#CybotCookiebotDialogBodyLevelButtonLevelOptinAllowAll",
        "#CybotCookiebotDialogBodyButtonAccept",
        "#CybotCookiebotDialogBodyLevelButtonAccept",
        "#iccm-btn-accept-all", "#iccm-accept", "#iccm-accept-button",
        ".iccm-btn-accept", "[data-iccm-action='accept-all']", "[data-iccm-action='accept']",
    };
    // Text fallbacks – only clicked while a banner is known to be visible.
    private static final String[] CONSENT_TEXT_SELECTORS = {
        "button:has-text('Összes süti engedélyezése')",
        "button:has-text('Elfogadom az összeset')", "button:has-text('Mindet elfogadom')",
        "button:has-text('Elfogadom')", "button:has-text('Accept all')",
    };
    private static final String CONSENT_DIALOG_SELECTOR = "#CybotCookiebotDialog";

    private static final String LISTING_WAIT_SELECTOR =
        "a.listing-card"                                    +
        ", [data-testid='listing-card']"                    +
        ", div.listing-card"                                +
        ", article.listing-card"                            +
        ", [class*='listing-card']:not(script):not(style)";

    // Resolves to 'listings', 'empty' (ingatlan.com's "0 találat" page) or null while still loading.
    private static final String PAGE_STATE_JS = """
            sel => {
                if (document.querySelector(sel)) return 'listings';
                const text = document.body ? document.body.innerText : '';
                return /Most nincs olyan ingatlan|(^|\\D)0 találat/.test(text) ? 'empty' : null;
            }""";

    private enum PageState { LISTINGS, EMPTY, TIMEOUT }

    // Container ingatlan.com uses for "similar listings nearby" once real results run out.
    private static final String EXTENDED_LIST_SELECTOR = "[data-controller~='listings-page--extended-list']";

    // Used ONLY to detect whether more results exist beyond the current page – never clicked.
    private static final String[] NEXT_PAGE_SELECTORS = {
        "a[aria-label='Következő oldal']",
        "a[onclick*='paginationNextPageClickEvent']",
        "a[rel='next']",
    };

    // Cloudflare "Csak egy gyors ellenőrzés" / "Just a moment" interstitial.
    private static final String[] CLOUDFLARE_TITLES = {"Csak egy gyors ellenőrzés", "Just a moment", "Egy pillanat"};
    private static final String   CLOUDFLARE_SELECTOR =
            "#challenge-form, #challenge-stage, [name='cf-turnstile-response'], iframe[src*='challenges.cloudflare.com']";

    private static final int MIN_FILTER_DELAY_MS = 2_000;
    private static final int MAX_FILTER_DELAY_MS = 5_000;

    private final AppConfig      config;
    private final Playwright     playwright;
    private final BufferedReader stdin = new BufferedReader(new InputStreamReader(System.in));
    private final Random         random = new Random();
    private boolean stoppedEarly;

    public PlaywrightScraper(AppConfig config) {
        this.config     = config;
        this.playwright = Playwright.create();
    }

    // ── Public entry point ───────────────────────────────────────────────────────

    /**
     * Scrapes every configured filter URL and returns the combined results.
     * All filters share one browser session so cookie consent persists.
     */
    public List<ScrapedListing> scrapeAllPages(Set<String> discardedIds, FilterListener listener) throws Exception {
        List<String> filterUrls = config.getFilterUrls();
        if (filterUrls.isEmpty()) {
            log.warn("No filter URL(s) configured – nothing to scrape.");
            return List.of();
        }
        List<ScrapedListing> all = new ArrayList<>();
        BrowserSession session = openSession();
        try {
            Page page = session.page();
            for (int i = 0; i < filterUrls.size(); i++) {
                String filterUrl = filterUrls.get(i);
                Map<String, ScrapedListing> collected = new LinkedHashMap<>();
                boolean stop;
                boolean failed = false;
                try {
                    if (i > 0) page.waitForTimeout(MIN_FILTER_DELAY_MS
                            + random.nextInt(MAX_FILTER_DELAY_MS - MIN_FILTER_DELAY_MS));
                    log.info("── Filter {}/{}: {}", i + 1, filterUrls.size(), filterUrl);
                    stop = scrapeFilter(page, filterUrl, discardedIds, collected);
                } catch (PlaywrightException e) {
                    log.error("Browser error on '{}' – stopping and keeping the {} listing(s) scraped on it: {}",
                            settlementOf(filterUrl), collected.size(), e.getMessage().lines().findFirst().orElse(""));
                    stop = failed = true;
                }

                List<ScrapedListing> listings = List.copyOf(collected.values());
                all.addAll(listings);
                listener.onFilterDone(filterUrl, listings);

                if (stop) {
                    stoppedEarly = failed || i < filterUrls.size() - 1;
                    log.info("Stopping – skipping remaining {} filter(s).", filterUrls.size() - i - 1);
                    break;
                }
            }
        } finally {
            session.close();
        }
        log.info("=== Scraping finished: {} active listing(s) across {} filter(s). ===",
                all.size(), filterUrls.size());
        return all;
    }

    /** {@code true} if the run stopped (user or browser error) before all filters were scraped. */
    public boolean isStoppedEarly() {
        return stoppedEarly;
    }

    /** Called after every filter – also a stopped or failed one – so results are saved right away. */
    @FunctionalInterface
    public interface FilterListener {
        void onFilterDone(String filterUrl, List<ScrapedListing> listings) throws Exception;
    }

    // ── Single-filter scrape (user-driven pagination) ───────────────────────────

    private enum UserAction { SCRAPE_AGAIN, NEXT_FILTER, STOP }

    private enum ChallengeAction { CONTINUE, SKIP, STOP }

    /**
     * Scrapes one filter into {@code collected} (filled in place, so the caller keeps
     * partial results if the browser fails).
     *
     * @return {@code true} if the whole run should stop
     */
    private boolean scrapeFilter(Page page, String filterUrl, Set<String> discardedIds,
                                 Map<String, ScrapedListing> collected) {
        log.info("Navigating: {}", filterUrl);
        page.navigate(filterUrl,
                new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));

        // ── Step 1: give a Cloudflare check a moment to pass on its own, then
        //            try automatic cookie/consent acceptance
        waitForCloudflareToClear(page, 8_000);
        if (!isCloudflareChallenge(page)) acceptCookiesIfNeeded(page);

        // ── Step 2: while still challenged, let the user deal with it ────────────
        while (isCloudflareChallenge(page) || isBlockedPage(page) || isConsentStillVisible(page)) {
            if (config.isHeadless()) {
                log.warn("⚠ Page is challenged (bot-detection / consent) and browser is headless – skipping.");
                log.warn("  Set scraper.headless=false to allow manual intervention.");
                log.warn("  URL: {}", filterUrl);
                saveScreenshot(page, "scraper-blocked");
                return false;
            }
            switch (waitForUserToClearChallenge(page, filterUrl)) {
                case SKIP -> {
                    log.info("User skipped this search: {}", filterUrl);
                    return false;
                }
                case STOP -> {
                    log.info("User stopped the run on a challenge page.");
                    return true;
                }
                case CONTINUE -> {
                    if (!isCloudflareChallenge(page)) acceptCookiesIfNeeded(page);
                }
            }
        }

        // ── Step 3: scrape the open page, then let the user decide what's next ──
        int scrapeNo = 0;
        while (true) {
            int newCount = 0;
            PageState state = waitForListings(page, filterUrl);
            if (state == PageState.EMPTY && collected.isEmpty()) {
                log.info("  → No results for this search – moving on.");
                return false;
            }
            if (state == PageState.LISTINGS) {
                scrapeNo++;
                try {
                    page.waitForLoadState(LoadState.NETWORKIDLE,
                            new Page.WaitForLoadStateOptions().setTimeout(10_000));
                } catch (PlaywrightException ignored) {}

                List<ScrapedListing> listings = extractListings(page);
                int skipped = 0;
                for (ScrapedListing l : listings) {
                    if (discardedIds.contains(l.id())) skipped++;
                    else if (collected.putIfAbsent(l.id(), l) == null) newCount++;
                }
                if (skipped > 0) log.debug("  Skipped {} discarded listing(s).", skipped);
                log.info("  → Scrape #{}: {} listing(s) extracted, {} new, {} total for this filter.",
                        scrapeNo, listings.size(), newCount, collected.size());
            }

            boolean nearbyOnly = hasExtendedResults(page);
            if (nearbyOnly) log.info("  Nearby-settlement results present on this page – excluded.");
            boolean hasNext = !nearbyOnly && hasNextPageButton(page);

            if (state == PageState.LISTINGS && nearbyOnly && collected.isEmpty()) {
                log.info("  → Only nearby-settlement results for this search – moving on.");
                return false;
            }

            if (config.isHeadless()) {
                if (hasNext) {
                    log.warn("⚠ More listings exist beyond this page, but the browser is headless – "
                            + "they were MISSED. Set scraper.headless=false to paginate manually.");
                    log.warn("  Filter URL: {}", filterUrl);
                }
                return false;
            }

            UserAction action = askUserNextAction(filterUrl, page.url(), scrapeNo,
                    newCount, collected.size(), hasNext, nearbyOnly);
            switch (action) {
                case SCRAPE_AGAIN -> log.info("User requested scrape of current page: {}", page.url());
                case NEXT_FILTER  -> { return false; }
                case STOP         -> { return true; }
            }
        }
    }

    /** Returns {@code true} if a next-page link is present in the DOM (never clicked). */
    private boolean hasNextPageButton(Page page) {
        for (String sel : NEXT_PAGE_SELECTORS) {
            try {
                if (page.querySelector(sel) != null) return true;
            } catch (PlaywrightException ignored) {}
        }
        return false;
    }

    /** Returns {@code true} if the page contains the "similar listings nearby" block. */
    private boolean hasExtendedResults(Page page) {
        try {
            return page.querySelector(EXTENDED_LIST_SELECTOR) != null;
        } catch (PlaywrightException ignored) {
            return false;
        }
    }

    // ── User prompts ─────────────────────────────────────────────────────────────

    /**
     * Tells the user the current page has been scraped and asks what to do next:
     * scrape the page now open in the browser (e.g. after manually moving to page 2),
     * move on to the next filter, or stop entirely.
     */
    private UserAction askUserNextAction(String filterUrl, String currentUrl, int scrapeNo,
                                         int newCount, int totalCount, boolean hasNext,
                                         boolean nearbyOnly) {
        String settlement = settlementOf(filterUrl);
        String nextInfo = hasNext ? "YES"
                : nearbyOnly ? "no (only nearby settlements follow)"
                : "no";
        String message = """
                Search: %s
                Current page: %s

                Scrapes on this search: %d
                Last scrape: %d new listing(s), %d total for this search.
                Next page available: %s

                To scrape another page, navigate to it in the browser first,
                then press "Scrape this page".
                """.formatted(settlement, currentUrl, scrapeNo, newCount, totalCount, nextInfo);
        log.info("Scrape finished – waiting for user decision.\n{}", message);

        String[] options = {"Scrape this page", "Next search", "Stop"};
        int choice = askWithDialog("ingatlan-radar – " + settlement, message, options, hasNext ? 0 : 1);
        if (choice == Integer.MIN_VALUE) choice = askNextActionOnConsole(message);
        return switch (choice) {
            case 0  -> UserAction.SCRAPE_AGAIN;
            case 2  -> UserAction.STOP;
            default -> UserAction.NEXT_FILTER;
        };
    }

    /**
     * Pauses the scraper until the user has resolved the cookie consent / CAPTCHA
     * in the browser window.
     *
     * <p><i>Stop</i> ends the run gracefully: everything scraped so far is saved.</p>
     */
    private ChallengeAction waitForUserToClearChallenge(Page page, String filterUrl) {
        saveScreenshot(page, "scraper-challenge");
        String settlement = settlementOf(filterUrl);
        String message = """
                ingatlan.com is showing a cookie consent / CAPTCHA challenge
                (e.g. Cloudflare "Csak egy gyors ellenőrzés").

                1. Switch to the browser window.
                2. Accept the cookies / tick the "I am human" box.
                3. Wait until the listing page is fully loaded.
                4. Press "Continue" to start scraping.

                If the check keeps coming back (your IP is blocked), press "Stop":
                everything scraped so far is saved.

                Search: %s
                """.formatted(settlement);
        log.warn("⚠ Manual intervention required – waiting for user.\n{}", message);

        String[] options = {"Continue", "Skip this search", "Stop"};
        int choice = askWithDialog("ingatlan-radar – action needed", message, options, 0);
        if (choice == Integer.MIN_VALUE) choice = askContinueOnConsole(message);
        if (choice == 1) return ChallengeAction.SKIP;
        if (choice == 2) return ChallengeAction.STOP;

        log.info("User confirmed – continuing scrape for: {}", filterUrl);
        try { page.waitForLoadState(LoadState.DOMCONTENTLOADED,
                new Page.WaitForLoadStateOptions().setTimeout(15_000)); }
        catch (PlaywrightException ignored) {}
        return ChallengeAction.CONTINUE;
    }

    /**
     * Shows an always-on-top option dialog and beeps.
     *
     * @return the chosen option index, {@link JOptionPane#CLOSED_OPTION} if closed,
     *         or {@link Integer#MIN_VALUE} if no dialog could be shown
     */
    private int askWithDialog(String title, String message, String[] options, int defaultIdx) {
        if (GraphicsEnvironment.isHeadless()) return Integer.MIN_VALUE;
        try {
            Toolkit.getDefaultToolkit().beep();
            AtomicInteger choice = new AtomicInteger(JOptionPane.CLOSED_OPTION);
            SwingUtilities.invokeAndWait(() -> {
                JFrame owner = new JFrame();
                owner.setUndecorated(true);
                owner.setAlwaysOnTop(true);
                owner.setLocationRelativeTo(null);
                owner.setVisible(true);
                try {
                    choice.set(JOptionPane.showOptionDialog(owner, message, title,
                            JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null,
                            options, options[defaultIdx]));
                } finally {
                    owner.dispose();
                }
            });
            return choice.get();
        } catch (Exception e) {
            log.warn("Could not show dialog ({}) – falling back to console.", e.getMessage());
            return Integer.MIN_VALUE;
        }
    }

    private int askNextActionOnConsole(String message) {
        System.out.println();
        System.out.println(message);
        while (true) {
            String input = readConsoleLine(">>> [s] scrape this page, [n] next search (default), [q] stop: ");
            if (input == null) return 1;
            switch (input.trim().toLowerCase()) {
                case "s"     -> { return 0; }
                case "n", "" -> { return 1; }
                case "q"     -> { return 2; }
                default      -> System.out.println("Unknown option: " + input);
            }
        }
    }

    private int askContinueOnConsole(String message) {
        System.out.println();
        System.out.println(message);
        String input = readConsoleLine(">>> ENTER = continue, 'skip' = skip this search, 'q' = stop and save: ");
        if (input == null) return 2;
        return switch (input.trim().toLowerCase()) {
            case "skip" -> 1;
            case "q"    -> 2;
            default     -> 0;
        };
    }

    /** Returns the next console line, or {@code null} if stdin is unavailable. */
    private String readConsoleLine(String prompt) {
        System.out.print(prompt);
        System.out.flush();
        try {
            return stdin.readLine();
        } catch (Exception e) {
            log.warn("Could not read from stdin ({}).", e.getMessage());
            return null;
        }
    }

    private static String settlementOf(String filterUrl) {
        String[] parts = filterUrl.split("\\+");
        return parts[parts.length - 1];
    }

    // ── Browser / context helpers ────────────────────────────────────────────────

    /** The page used for scraping plus how to clean up after the run. */
    private record BrowserSession(Page page, Runnable closer) {
        void close() {
            try { closer.run(); } catch (PlaywrightException e) { log.debug("Closing browser: {}", e.getMessage()); }
        }
    }

    /**
     * Opens the browser.  No user-agent override, fake navigator properties or resource
     * blocking: Cloudflare compares those against the real browser and loops its
     * "are you human" check when they don't match.
     */
    private BrowserSession openSession() {
        String cdpUrl = config.getCdpUrl();
        if (!cdpUrl.isEmpty()) {
            Browser browser = playwright.chromium().connectOverCDP(cdpUrl);
            BrowserContext ctx = browser.contexts().isEmpty() ? browser.newContext() : browser.contexts().get(0);
            Page page = ctx.newPage();
            log.info("Attached to your Chrome at {} – it stays open after the run.", cdpUrl);
            return new BrowserSession(page, page::close);
        }

        Path profile = config.getBrowserProfileDir();
        String channel = config.getBrowserChannel();
        BrowserContext ctx;
        try {
            ctx = launchPersistent(profile, channel);
        } catch (PlaywrightException e) {
            if (channel.isEmpty()) throw e;
            log.warn("Could not start browser channel '{}' ({}) – falling back to bundled Chromium.",
                    channel, e.getMessage().lines().findFirst().orElse(""));
            ctx = launchPersistent(profile, "");
        }
        log.info("Browser launched (channel={}, headless={}, profile={}).",
                channel.isEmpty() ? "bundled chromium" : channel, config.isHeadless(), profile);
        Page page = ctx.pages().isEmpty() ? ctx.newPage() : ctx.pages().get(0);
        return new BrowserSession(page, ctx::close);
    }

    private BrowserContext launchPersistent(Path profile, String channel) {
        BrowserType.LaunchPersistentContextOptions options = new BrowserType.LaunchPersistentContextOptions()
                .setHeadless(config.isHeadless())
                .setIgnoreDefaultArgs(List.of("--enable-automation"))
                .setArgs(List.of("--disable-blink-features=AutomationControlled", "--start-maximized"))
                .setLocale("hu-HU")
                .setTimezoneId("Europe/Budapest")
                .setViewportSize((ViewportSize) null);
        if (!channel.isEmpty()) options.setChannel(channel);
        return playwright.chromium().launchPersistentContext(profile, options);
    }

    /** Returns {@code true} while Cloudflare's "Csak egy gyors ellenőrzés" check is shown. */
    private boolean isCloudflareChallenge(Page page) {
        try {
            String title = page.title();
            if (title != null) {
                for (String t : CLOUDFLARE_TITLES) if (title.contains(t)) return true;
            }
            return page.querySelector(CLOUDFLARE_SELECTOR) != null;
        } catch (PlaywrightException ignored) {
            return false; // page is navigating – check again later
        }
    }

    /** Non-interactive Cloudflare checks often pass by themselves within a few seconds. */
    private void waitForCloudflareToClear(Page page, int timeoutMs) {
        if (!isCloudflareChallenge(page)) return;
        log.info("Cloudflare check detected – waiting up to {} s for it to pass.", timeoutMs / 1000);
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (isCloudflareChallenge(page) && System.currentTimeMillis() < deadline) {
            page.waitForTimeout(1_000);
        }
    }

    // ── Consent handling ─────────────────────────────────────────────────────────

    /**
     * Waits for the consent banner (Cookiebot loads asynchronously) and clicks the
     * first <em>visible</em> accept button.  Skipped once consent has been given in
     * this run, since the shared context keeps the consent cookie.
     */
    private void acceptCookiesIfNeeded(Page page) {
        if (hasConsentCookie(page)) {
            log.debug("Consent cookie already present – skipping banner handling.");
            return;
        }
        long deadline = System.currentTimeMillis() + CONSENT_WAIT_MS;
        while (!isConsentStillVisible(page)) {
            if (hasConsentCookie(page) || System.currentTimeMillis() > deadline) {
                log.debug("No consent banner within {} ms – continuing.", CONSENT_WAIT_MS);
                return;
            }
            page.waitForTimeout(500);
        }
        log.info("Consent banner detected – accepting.");
        if (clickFirstVisible(page, CONSENT_BUTTON_SELECTORS) || clickFirstVisible(page, CONSENT_TEXT_SELECTORS)) {
            page.waitForTimeout(COOKIE_SETTLE_MS);
            log.info(isConsentStillVisible(page)
                    ? "Consent banner still visible after click."
                    : "Consent banner dismissed.");
        } else {
            log.warn("Consent banner visible but no known accept button found.");
        }
    }

    private boolean clickFirstVisible(Page page, String[] selectors) {
        for (String sel : selectors) {
            try {
                Locator btn = page.locator(sel).first();
                if (btn.isVisible()) {
                    btn.click(new Locator.ClickOptions().setTimeout(5_000));
                    log.debug("Clicked consent button: {}", sel);
                    return true;
                }
            } catch (PlaywrightException e) {
                log.debug("Could not click '{}': {}", sel, e.getMessage());
            }
        }
        return false;
    }

    /** Returns {@code true} if the consent banner (or one of its accept buttons) is visible. */
    private boolean isConsentStillVisible(Page page) {
        if (isVisible(page, CONSENT_DIALOG_SELECTOR)) return true;
        for (String sel : CONSENT_BUTTON_SELECTORS) {
            if (isVisible(page, sel)) return true;
        }
        return false;
    }

    private boolean isVisible(Page page, String selector) {
        try {
            return page.locator(selector).first().isVisible();
        } catch (PlaywrightException ignored) {
            return false;
        }
    }

    private boolean hasConsentCookie(Page page) {
        try {
            return page.context().cookies(BASE_URL).stream()
                    .anyMatch(c -> CONSENT_COOKIE.equals(c.name));
        } catch (PlaywrightException ignored) {
            return false;
        }
    }

    // ── Listing extraction ────────────────────────────────────────────────────────

    private List<ScrapedListing> extractListings(Page page) {
        String js = "(() => {" +
            "const BASE = 'https://ingatlan.com';" +
            "const EXTENDED = '[data-listings-page--results-listing-is-extended-listing-value=\"true\"]," +
            "                  [data-controller~=\"listings-page--extended-list\"]';" +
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
            "cards = cards.filter(c => !c.closest(EXTENDED));" +
            "for (const card of cards) {" +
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
            "    const priceEl = Array.from(card.querySelectorAll('.listing-card-price,.price--main,.fw-bold.fs-5'))" +
            "        .find(e => /Ft/.test(e.textContent));" +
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
            "    results.push({id,href,price,location,size,plotArea,rooms,coordinates:'',imageUrl});" +
            "}" +
            "return results;" +
            "})()";
        Object raw = page.evaluate(js);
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
                        log.debug("  #{}: {} | {}", id, str(map,"location"), str(map,"price"));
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

    /** Waits until the page shows listing cards or ingatlan.com's "no results" message. */
    private PageState waitForListings(Page page, String filterUrl) {
        try {
            Object state = page.waitForFunction(PAGE_STATE_JS, LISTING_WAIT_SELECTOR,
                    new Page.WaitForFunctionOptions()
                            .setTimeout(LISTING_WAIT_MS)
                            .setPollingInterval(500)).jsonValue();
            return "empty".equals(state) ? PageState.EMPTY : PageState.LISTINGS;
        } catch (PlaywrightException pe) {
            log.warn("No listings found after {}ms.", LISTING_WAIT_MS);
            log.warn("  Title : '{}'", page.title());
            log.warn("  URL   : {}", page.url());
            log.warn("  Filter: {}", filterUrl);
            saveScreenshot(page, "scraper-no-listings");
            return PageState.TIMEOUT;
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
        playwright.close();
        log.info("Browser and Playwright runtime closed.");
    }
}
