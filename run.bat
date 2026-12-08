@echo off
setlocal
rem ---------------------------------------------------------------
rem  One-click runner for the RBAC project (Windows).
rem
rem  run.bat                    lab1 demo, family from db.current
rem  run.bat sqlite             lab1 demo, force SQLite
rem  run.bat all                lab1 demo, every configured family
rem  run.bat service            lab3 business demo, family from db.current
rem  run.bat service sqlite     lab3 business demo, force SQLite
rem  run.bat composite          lab2 composite pattern client comparison
rem  run.bat monitor            lab4 business event notification demo
rem  run.bat security           lab5 API security and proxy demo
rem  run.bat api                lab6 REST server on port 8080
rem
rem  Only "demo", "service", "composite", "monitor", "security" and "api" are read as program names;
rem  anything else is treated as a family, so the old "run.bat sqlite" still works.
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

set "PROG=%~1"
set "FAMILY=%~2"

if /i "%PROG%"=="demo" goto PROGRAM_READY
if /i "%PROG%"=="service" goto PROGRAM_READY
if /i "%PROG%"=="composite" goto PROGRAM_READY
if /i "%PROG%"=="monitor" goto PROGRAM_READY
if /i "%PROG%"=="security" goto PROGRAM_READY
if /i "%PROG%"=="api" goto PROGRAM_READY

rem First argument is not a program name, so treat it as a family.
set "FAMILY=%~1"
set "PROG=demo"

:PROGRAM_READY
rem The business demo runs one family at a time, so "all" means "use db.current".
if /i "%PROG%"=="service" (
    if /i "%FAMILY%"=="all" set "FAMILY="
)
if /i "%PROG%"=="monitor" (
    if /i "%FAMILY%"=="all" set "FAMILY="
)
if /i "%PROG%"=="security" (
    if /i "%FAMILY%"=="all" set "FAMILY="
)
if /i "%PROG%"=="api" (
    if /i "%FAMILY%"=="all" set "FAMILY="
)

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
if /i "%PROG%"=="composite" goto RUN_COMPOSITE
if /i "%PROG%"=="service" goto RUN_SERVICE
if /i "%PROG%"=="monitor" goto RUN_MONITOR
if /i "%PROG%"=="security" goto RUN_SECURITY
if /i "%PROG%"=="api" goto RUN_API

if "%FAMILY%"=="" goto RUN_DEMO_DEFAULT
if /i "%FAMILY%"=="all" goto RUN_DEMO_DEFAULT

echo [2/2] Running lab1 demo on family: %FAMILY%
java -cp "%CP%" com.rbac.demo.DemoMain %FAMILY%
goto REPORT

:RUN_DEMO_DEFAULT
echo [2/2] Running lab1 demo with db.current from db.properties ...
java -cp "%CP%" com.rbac.demo.DemoMain
goto REPORT

:RUN_SERVICE
if "%FAMILY%"=="" (
    echo [2/2] Running lab3 business demo with db.current from db.properties ...
    java -cp "%CP%" com.rbac.demo.BusinessClient
) else (
    echo [2/2] Running lab3 business demo on family: %FAMILY%
    java -cp "%CP%" com.rbac.demo.BusinessClient %FAMILY%
)
goto REPORT

:RUN_COMPOSITE
echo [2/2] Running lab2 composite client comparison (no database needed) ...
java -cp "%CP%" com.rbac.demo.CompositeClient
goto REPORT

:RUN_MONITOR
if "%FAMILY%"=="" (
    echo [2/2] Running lab4 event notification demo with db.current from db.properties ...
    java -cp "%CP%" com.rbac.demo.MonitorClient
) else (
    echo [2/2] Running lab4 event notification demo on family: %FAMILY%
    java -cp "%CP%" com.rbac.demo.MonitorClient %FAMILY%
)
goto REPORT

:RUN_SECURITY
if "%FAMILY%"=="" (
    echo [2/2] Running lab5 API security demo with db.current from db.properties ...
    java -cp "%CP%" com.rbac.demo.SecurityClient
) else (
    echo [2/2] Running lab5 API security demo on family: %FAMILY%
    java -cp "%CP%" com.rbac.demo.SecurityClient %FAMILY%
)
goto REPORT

:RUN_API
if "%FAMILY%"=="" (
    echo [2/2] Starting lab6 REST server on port 8080 with db.current from db.properties ...
    java -cp "%CP%" com.rbac.web.WebServerMain
) else (
    echo [2/2] Starting lab6 REST server on port 8080, family: %FAMILY%
    java -cp "%CP%" com.rbac.web.WebServerMain %FAMILY% 8080
)
goto REPORT

:REPORT
set "CODE=%ERRORLEVEL%"
echo.
if "%CODE%"=="0" (
    echo [DONE] Exit code 0.
) else (
    echo [FAILED] Exit code %CODE%. See the messages above.
    echo          If a database is unreachable, try: run.bat sqlite
    echo          For the business demo: run.bat service sqlite
    echo          For the event demo: run.bat monitor sqlite
    echo          For the security demo: run.bat security sqlite
    echo          For the lab6 API server: run.bat api sqlite
)
exit /b %CODE%
