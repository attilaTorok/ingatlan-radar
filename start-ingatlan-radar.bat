@echo off
rem ===========================================================================
rem  Ingatlan Radar launcher
rem    1. starts PostgreSQL in Docker (starts Docker Desktop if needed)
rem    2. builds the backend + scraper jars   (skip with:  --no-build)
rem    3. starts the backend and the frontend in their own windows
rem    4. opens http://localhost:5173 in the browser
rem  Close the "backend" / "frontend" windows to stop the app.
rem ===========================================================================
setlocal
title Ingatlan Radar launcher
cd /d "%~dp0"

set BACKEND_URL=http://localhost:8080/api/scraper/status
set FRONTEND_URL=http://localhost:5173
set BACKEND_JAR=radar-backend\radar-api\target\radar-api-1.0-SNAPSHOT.jar

rem -- 1. Docker / PostgreSQL --------------------------------------------------
echo [1/4] Starting PostgreSQL...
docker info >nul 2>&1
if not errorlevel 1 goto docker_ready
echo       Docker is not running - starting Docker Desktop...
if exist "%ProgramFiles%\Docker\Docker\Docker Desktop.exe" start "" "%ProgramFiles%\Docker\Docker\Docker Desktop.exe"
set /a tries=0
:wait_docker
timeout /t 3 /nobreak >nul
docker info >nul 2>&1
if not errorlevel 1 goto docker_ready
set /a tries+=1
if %tries% lss 60 goto wait_docker
echo       Docker did not start within 3 minutes. Start it manually and run this again.
pause
exit /b 1
:docker_ready
docker compose up -d postgres
if errorlevel 1 (
    echo       Could not start the postgres-ingatlandb container.
    pause
    exit /b 1
)

rem -- 2. Build ----------------------------------------------------------------
if /i "%~1"=="--no-build" goto build_done
echo [2/4] Building backend and scraper (mvn package)...
call mvn -q -DskipTests package
if errorlevel 1 (
    echo       Build failed - see the output above.
    pause
    exit /b 1
)
:build_done
if not exist "%BACKEND_JAR%" (
    echo       %BACKEND_JAR% not found - run without --no-build first.
    pause
    exit /b 1
)

rem -- 3. Backend + frontend ---------------------------------------------------
echo [3/4] Starting backend and frontend...
curl -s -o nul "%BACKEND_URL%" && (echo       Backend already running.) || start "Ingatlan Radar - backend" cmd /k java -jar "%BACKEND_JAR%"

if not exist "radar-frontend\node_modules" (
    echo       Installing frontend dependencies...
    pushd radar-frontend
    call npm install
    popd
)
curl -s -o nul "%FRONTEND_URL%" && (echo       Frontend already running.) || start "Ingatlan Radar - frontend" /d "%~dp0radar-frontend" cmd /k npm run dev

rem -- 4. Wait for the backend, then open the browser --------------------------
echo [4/4] Waiting for the backend to come up...
set /a tries=0
:wait_backend
curl -s -o nul "%BACKEND_URL%"
if not errorlevel 1 goto open_browser
set /a tries+=1
if %tries% geq 90 goto open_browser
timeout /t 2 /nobreak >nul
goto wait_backend

:open_browser
start "" "%FRONTEND_URL%"
echo Ingatlan Radar is running. You can close this window.
timeout /t 5 >nul
endlocal
