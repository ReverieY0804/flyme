@echo off
REM =====================================================================
REM  One-click build for both LSPosed modules on a machine without Android
REM  Studio's bundled Gradle.  Everything is downloaded into R:\ if it is
REM  missing (Gradle 8.9 + Microsoft OpenJDK 17), so no PATH changes needed.
REM
REM  Usage:  build-all.cmd  [debug|release]
REM =====================================================================
setlocal

set "ROOT=%~dp0"
set "WORK=R:\"
set "GRADLE_DIST=%WORK%gradle_dist\gradle-8.9"
set "JAVA_DIR=%WORK%jdk\jdk-17.0.13+11"
set "SDK=%LOCALAPPDATA%\Android\Sdk"
set "TASK=assembleDebug"
if /I "%~1"=="release" set "TASK=assembleRelease"

echo [1/4] checking JDK...
if not exist "%JAVA_DIR%\bin\java.exe" (
    echo     downloading Microsoft OpenJDK 17 ...
    if not exist "%WORK%jdk" mkdir "%WORK%jdk"
    powershell -NoProfile -Command "Invoke-WebRequest -Uri https://aka.ms/download-jdk/microsoft-jdk-17.0.13-windows-x64.zip -OutFile '%WORK%jdk\jdk.zip'"
    powershell -NoProfile -Command "Expand-Archive -Path '%WORK%jdk\jdk.zip' -DestinationPath '%WORK%jdk' -Force"
)
set "JAVA_HOME=%JAVA_DIR%"
set "PATH=%JAVA_HOME%\bin;%PATH%"

echo [2/4] checking Gradle...
if not exist "%GRADLE_DIST%\bin\gradle.bat" (
    echo     downloading Gradle 8.9 ...
    if not exist "%WORK%gradle_dist" mkdir "%WORK%gradle_dist"
    powershell -NoProfile -Command "Invoke-WebRequest -Uri https://downloads.gradle.org/distributions/gradle-8.9-bin.zip -OutFile '%WORK%gradle-8.9-bin.zip'"
    powershell -NoProfile -Command "Expand-Archive -Path '%WORK%gradle-8.9-bin.zip' -DestinationPath '%WORK%gradle_dist' -Force"
)

echo [3/4] writing local.properties for both projects...
for %%P in (FlymeDesk FlymeTakeover) do (
    > "%ROOT%%%P\local.properties" echo sdk.dir=%SDK:\=\\%
)

echo [4/4] building (%TASK%) ...
call "%GRADLE_DIST%\bin\gradle.bat" -p "%ROOT%FlymeDesk" %TASK% --console=plain || goto :fail
call "%GRADLE_DIST%\bin\gradle.bat" -p "%ROOT%FlymeTakeover" %TASK% --console=plain || goto :fail

echo.
echo  APKs:
dir /b "%ROOT%FlymeDesk\app\build\outputs\apk\debug\*.apk" 2>nul
dir /b "%ROOT%FlymeTakeover\app\build\outputs\apk\debug\*.apk" 2>nul
echo Done.
goto :eof

:fail
echo Build FAILED.
exit /b 1