@echo off
REM ===========================================================
REM  Restore the Google ADB (WinUSB) driver for the Xiaomi phone
REM  Run this file AS ADMINISTRATOR (right click -> Run as administrator)
REM  What it does:
REM    1. remembers the phone's ADB interface instance id
REM    2. removes the current device node (currently bound to the
REM       Zadig/libwdi WinUSB driver, which makes adb.exe see nothing)
REM    3. rescans so Windows re-installs the Google Android ADB driver
REM ===========================================================
setlocal enabledelayedexpansion

echo === Android adb interfaces currently present ===
pnputil /enum-devices /class USBDevice /connected
echo.

set "FOUND="
for /f "delims=" %%A in ('pnputil /enum-devices /class USBDevice /connected ^| findstr /i /c:"USB\VID_2717"') do (
    echo %%A | findstr /i "MI_01" >nul && set "FOUND=%%A"
)
if not defined FOUND (
    for /f "delims=" %%A in ('pnputil /enum-devices /connected ^| findstr /i /c:"MI_01"') do set "FOUND=%%A"
)

if not defined FOUND (
    echo [ERROR] no ADB interface found. Open Settings on the phone:
    echo         Developer options -^> USB debugging ON, then choose "File transfer ^(MTP^)"
    echo         and accept the RSA prompt. Re-run this script afterwards.
    pause
    exit /b 1
)

set "FOUND=!FOUND: =!"
echo.
echo Target instance : !FOUND!
echo.

echo === removing device node ===
pnputil /remove-device "!FOUND!"
if errorlevel 1 (
    echo [WARN] remove-device failed, trying /force
    pnputil /remove-device "!FOUND!" /force
)
echo.

echo === rescanning hardware ===
pnputil /scan-devices
echo.

echo === reinstalling Google ADB driver (oem97.inf if present) ===
if exist "%SystemRoot%\INF\oem97.inf" pnputil /add-driver "%SystemRoot%\INF\oem97.inf" /install
echo.

echo === done. verify with:  adb devices ===
pause