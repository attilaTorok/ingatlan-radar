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

## Scraper – Daily Scheduled Runs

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

Edit `C:\tools\ingatlan-scraper\scraper.properties` with your desired filter URL and page limit if the bundled defaults are not what you want.

---

### Schedule it on Windows (Task Scheduler)

The important setting is **"Start the task as soon as possible after a scheduled start is missed"** — this ensures the scraper still runs even if the machine was switched off at the scheduled time.

#### Option A – Import a ready-made XML task

1. Save the following as `C:\tools\ingatlan-scraper\scraper-task.xml`  
   (adjust the `StartBoundary` date and `java.exe` path to match your machine):

```xml
<?xml version="1.0" encoding="UTF-16"?>
<Task version="1.2" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task">
  <RegistrationInfo>
    <Description>Scrapes ingatlan.com listings daily and buffers results in the local H2 staging DB.</Description>
  </RegistrationInfo>
  <Triggers>
    <CalendarTrigger>
      <!-- Change to tomorrow's date; the task repeats every day at 08:00 -->
      <StartBoundary>2026-07-17T08:00:00</StartBoundary>
      <Enabled>true</Enabled>
      <ScheduleByDay>
        <DaysInterval>1</DaysInterval>
      </ScheduleByDay>
    </CalendarTrigger>
  </Triggers>
  <Principals>
    <Principal id="Author">
      <!-- Replace with your Windows username -->
      <UserId>YOURMACHINE\YourUsername</UserId>
      <LogonType>InteractiveToken</LogonType>
      <RunLevel>LeastPrivilege</RunLevel>
    </Principal>
  </Principals>
  <Settings>
    <!-- Run immediately if the machine was off at the scheduled time -->
    <StartWhenAvailable>true</StartWhenAvailable>
    <!-- Kill the task if it runs longer than 2 hours (safety guard) -->
    <ExecutionTimeLimit>PT2H</ExecutionTimeLimit>
    <!-- Don't start a second instance if the first is still running -->
    <MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy>
    <DisallowStartIfOnBatteries>false</DisallowStartIfOnBatteries>
    <StopIfGoingOnBatteries>false</StopIfGoingOnBatteries>
  </Settings>
  <Actions Context="Author">
    <Exec>
      <!-- Make sure java.exe is on PATH, or use the full path below -->
      <Command>java</Command>
      <Arguments>-jar "C:\tools\ingatlan-scraper\radar-scraper.jar"</Arguments>
      <WorkingDirectory>C:\tools\ingatlan-scraper</WorkingDirectory>
    </Exec>
  </Actions>
</Task>
```

2. Register it from an **elevated** PowerShell prompt:

```powershell
schtasks /Create /XML "C:\tools\ingatlan-scraper\scraper-task.xml" /TN "IngatlanRadarScraper" /F
```

3. Verify it was created:

```powershell
schtasks /Query /TN "IngatlanRadarScraper" /FO LIST /V
```

4. Run it once right now to test:

```powershell
schtasks /Run /TN "IngatlanRadarScraper"
```

#### Option B – Configure via the GUI

1. Open **Task Scheduler** (`taskschd.msc`).
2. Click **Create Task…** (not "Create Basic Task").
3. **General** tab → give it a name, e.g. `IngatlanRadarScraper`.
4. **Triggers** tab → New → Daily, start time `08:00`, recur every `1` day.
5. **Actions** tab → New:
   - Program: `java`
   - Arguments: `-jar "C:\tools\ingatlan-scraper\radar-scraper.jar"`
   - Start in: `C:\tools\ingatlan-scraper`
6. **Settings** tab → tick **"Run task as soon as possible after a scheduled start is missed"** ← this is the key checkbox.
7. Click OK and enter your password when prompted.

#### Verify Java is on PATH

The task calls `java` without a full path. Confirm it is visible system-wide:

```powershell
java -version
```

If not found, either use the full path to `java.exe` in the task (e.g. `C:\Program Files\Java\jdk-21\bin\java.exe`) or add the JDK `bin` folder to the **system** `PATH` environment variable (not just user PATH, because the task may run in a different session).

