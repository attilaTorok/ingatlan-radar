# ingatlan-radar

## How to Start the Frontend
```
cd C:\dev\ingatlan-radar\radar-frontend
npm install        # first time only
npm run dev        # starts on http://localhost:5173
```

## How to Start the Database (Docker)
```
cd C:\dev\ingatlan-radar
docker compose up -d
```

---

## Scraper – Manual Run

### How data accumulates (nothing is ever overwritten)

The scraper uses a **two-database architecture** so it can run completely independently of the main backend:

```
  Each scraper run
  ─────────────────────────────────────────────────────────────
  radar-scraper-staging.mv.db   (H2 file, always accessible)
    │
    ├─ New listing found          → INSERT into STAGING_LISTING
    │                               + INSERT initial price into STAGING_PRICE_HISTORY
    │
    ├─ Known listing, same price  → UPDATE last_scraped only
    │
    └─ Known listing, price drop  → UPDATE last_scraped
                                    + INSERT new row in STAGING_PRICE_HISTORY

  Backend startup (ScraperStagingImporter)
  ─────────────────────────────────────────────────────────────
    Reads STAGING_LISTING / STAGING_PRICE_HISTORY (imported = false)
    → upserts into the main PostgreSQL database
    → marks those rows imported = true
    → copies current DISCARDED status back into DISCARDED_ID_CACHE
       (so the next scraper run automatically skips listings you dismissed)
```

**Key points:**
- The H2 staging database (`~/radar-scraper-staging.mv.db`) is a **persistent file** that grows over time.  
  Nothing is deleted or reset between runs.
- Running the scraper twice in one day is safe — the second run just refreshes the `last_scraped` timestamps and picks up any price changes.
- If the main backend is offline when the scraper runs, all data is safely buffered in H2 and will be imported the next time the backend starts.

---

### Build the fat jar

```
cd C:\dev\ingatlan-radar
mvn -pl radar-scraper package -am -DskipTests
```

The output is `radar-scraper\target\radar-scraper-1.0-SNAPSHOT.jar`.  
Copy that jar **and** a `scraper.properties` file to a stable folder (e.g. `C:\tools\ingatlan-scraper\`) so Maven `clean` can never delete it:

```
mkdir C:\tools\ingatlan-scraper
copy radar-scraper\target\radar-scraper-1.0-SNAPSHOT.jar  C:\tools\ingatlan-scraper\radar-scraper.jar
copy radar-scraper\src\main\resources\scraper.properties  C:\tools\ingatlan-scraper\scraper.properties
```

Edit `C:\tools\ingatlan-scraper\scraper.properties` with your desired filter URLs and settlements.

---

### Run it manually

The scraper opens a **visible browser window** by default (`scraper.headless=false`).  
ingatlan.com sometimes shows a cookie/CAPTCHA challenge — the scraper tries to dismiss it automatically.
If it cannot, it pauses and **waits for you** to solve it in the open browser window, then press Enter in the console to continue.

```powershell
cd C:\tools\ingatlan-scraper
java -jar radar-scraper.jar
```

**Headless mode** (no visible window, fully automated — only works when ingatlan.com does not challenge you):

Set in `scraper.properties`:
```ini
scraper.headless=true
```

