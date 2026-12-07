@echo off
REM =====================================================================
REM  One-click build for the three modules on a machine without Android
REM  Studio's bundled Gradle.
REM
REM  Gradle 8.9 + Microsoft OpenJDK 17 are downloaded on first run into
REM  the directory named by FLYME_BUILD_HOME (default: %USERPROFILE%\.flyme-build).
REM  Nothing is installed system-wide and PATH is not modified.
REM
REM  Usage:  build-all.cmd  [debug|release]
REM
REM  Environment:
REM    FLYME_BUILD_HOME   where the toolchain is cached (optional)
REM    FLYME_SDK          Android SDK path (default: %LOCALAPPDATA%\Android\Sdk)
REM =====================================================================
setlocal EnableDelayedExpansion

set "ROOT=%~dp0"

REM --- locate a writable cache directory -------------------------------
if defined FLYME_BUILD_HOME (
    set "WORK=%FLYME_BUILD_HOME%"
) else (
    set "WORK=%USERPROFILE%\.flyme-build"
)
if not exist "%WORK%" mkdir "%WORK%" 2>nul
if not exist "%WORK%" (
    echo ERROR: cannot create build cache directory: %WORK%
    echo        set FLYME_BUILD_HOME to a writable path and retry.
    exit /b 1
)
REM normalise to a trailing backslash
if not "!WORK:~-1!"=="\" set "WORK=!WORK!\"

set "GRADLE_DIST=!WORK!gradle_dist\gradle-8.9"
set "JAVA_DIR=!WORK!jdk\jdk-17.0.13+11"

if defined FLYME_SDK (
    set "SDK=!FLYME_SDK!"
) else (
    set "SDK=!LOCALAPPDATA!\Android\Sdk"
)
if not exist "!SDK!" (
    echo ERROR: Android SDK not found at !SDK!
    echo        install Android SDK platform 34 + build-tools 34.0.0,
    echo        or set FLYME_SDK to its location.
    exit /b 1
)

set "TASK=assembleDebug"
if /I "%~1"=="release" set "TASK=assembleRelease"

echo Build cache : !WORK!
echo Android SDK : !SDK!
echo.

echo [1/4] checking JDK 17 ...
if not exist "!JAVA_DIR!\bin\java.exe" (
    echo     downloading Microsoft OpenJDK 17 ...
    if not exist "!WORK!jdk" mkdir "!WORK!jdk"
    powershell -NoProfile -Command "Invoke-WebRequest -Uri https://aka.ms/download-jdk/microsoft-jdk-17.0.13-windows-x64.zip -OutFile '!WORK!jdk\jdk.zip'"
    if errorlevel 1 goto :fail
    powershell -NoProfile -Command "Expand-Archive -Path '!WORK!jdk\jdk.zip' -DestinationPath '!WORK!jdk' -Force"
    if errorlevel 1 goto :fail
)
set "JAVA_HOME=!JAVA_DIR!"
set "PATH=!JAVA_HOME!\bin;!PATH!"

echo [2/4] checking Gradle 8.9 ...
if not exist "!GRADLE_DIST!\bin\gradle.bat" (
    echo     downloading Gradle 8.9 ...
    if not exist "!WORK!gradle_dist" mkdir "!WORK!gradle_dist"
    powershell -NoProfile -Command "Invoke-WebRequest -Uri https://downloads.gradle.org/distributions/gradle-8.9-bin.zip -OutFile '!WORK!gradle-8.9-bin.zip'"
    if errorlevel 1 goto :fail
    powershell -NoProfile -Command "Expand-Archive -Path '!WORK!gradle-8.9-bin.zip' -DestinationPath '!WORK!gradle_dist' -Force"
    if errorlevel 1 goto :fail
)

echo [3/4] writing local.properties for all projects ...
for %%P in (FlymeDesk FlymeTakeover MagicDrawer) do (
    > "%ROOT%%%P\local.properties" echo sdk.dir=!SDK:\=\\!
)

echo [4/4] building (!TASK!) ...
for %%P in (FlymeDesk FlymeTakeover MagicDrawer) do (
    echo     %%P ...
    call "!GRADLE_DIST!\bin\gradle.bat" -p "%ROOT%%%P" !TASK! --console=plain || goto :fail
)

echo.
echo  APKs:
dir /b "%ROOT%FlymeDesk\app\build\outputs\apk\debug\*.apk" 2>nul
dir /b "%ROOT%FlymeTakeover\app\build\outputs\apk\debug\*.apk" 2>nul
dir /b "%ROOT%MagicDrawer\app\build\outputs\apk\debug\*.apk" 2>nul
echo Done.
goto :eof

:fail
echo Build FAILED.
exit /b 1