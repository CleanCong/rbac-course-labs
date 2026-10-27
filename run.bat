@echo off
setlocal
rem ---------------------------------------------------------------
rem  One-click runner for the RBAC persistence demo (Windows).
rem
rem  run.bat          use the family set by db.current in db.properties
rem  run.bat sqlite   force SQLite (no database installation needed)
rem  run.bat mysql    force MySQL
rem  run.bat all      run every configured family and compare results
rem
rem  Requires JDK 17+. Maven is used when available; if it is absent,
rem  an already built target\classes is reused.
rem ---------------------------------------------------------------

cd /d "%~dp0"

where java >nul 2>nul
if errorlevel 1 (
    echo [ERROR] java not found. Install JDK 17 or newer and add it to PATH.
    echo         Check with: java -version
    exit /b 1
)

set "FAMILY=%~1"
set "CP=target\classes;target\lib\*"

rem ---- build ----
where mvn >nul 2>nul
if errorlevel 1 (
    if exist "target\classes\com\rbac\demo\DemoMain.class" (
        echo [SKIP] Maven not found, reusing the existing build in target\classes.
    ) else (
        echo [ERROR] Maven not found and no previous build exists.
        echo         Either install Maven, or open pom.xml in IntelliJ IDEA
        echo         and run com.rbac.demo.DemoMain directly.
        exit /b 1
    )
) else (
    echo [1/2] Building with Maven ...
    call mvn -B -q clean package
    if errorlevel 1 (
        echo [ERROR] Build failed. See the output above.
        exit /b 1
    )
)

rem ---- run ----
rem "all" means: leave db.current alone and let the demo walk every family
if "%FAMILY%"=="" goto RUN_DEFAULT
if /i "%FAMILY%"=="all" goto RUN_DEFAULT

echo [2/2] Running demo on family: %FAMILY%
java -cp "%CP%" com.rbac.demo.DemoMain %FAMILY%
goto REPORT

:RUN_DEFAULT
echo [2/2] Running demo with db.current from db.properties ...
java -cp "%CP%" com.rbac.demo.DemoMain

:REPORT

set "CODE=%ERRORLEVEL%"
echo.
if "%CODE%"=="0" (
    echo [DONE] Exit code 0.
) else (
    echo [FAILED] Exit code %CODE%. See the messages above.
    echo          If a database is unreachable, try: run.bat sqlite
)
exit /b %CODE%
