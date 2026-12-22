@echo off
REM ONDA TV (home screen) - installer from a Windows PC (adb over Wi-Fi)
REM (c) 2026 Alen Henjas - GPL-3.0
setlocal
title ONDA TV installer
set PKG=com.onda.home
set SVC=com.onda.home/com.onda.home.HomeKeyService
echo.
echo   ONDA TV - home screen for Google TV
echo   -----------------------------------
echo   On the TV enable Developer options and "USB debugging" first.
echo.
set /p TVIP=  TV IP address (Settings ^> Network ^> your Wi-Fi): 
if "%TVIP%"=="" goto :eof
if not exist "%~dp0platform-tools\adb.exe" (
  echo   Downloading Android platform-tools from Google...
  powershell -NoProfile -Command "Invoke-WebRequest https://dl.google.com/android/repository/platform-tools-latest-windows.zip -OutFile '%TEMP%\pt.zip'; Expand-Archive -Force '%TEMP%\pt.zip' '%~dp0'"
)
if not exist "%~dp0ONDA-TV.apk" (
  echo   Downloading ONDA TV...
  powershell -NoProfile -Command "Invoke-WebRequest https://alenhenjas.github.io/onda-tv/ONDA-TV.apk -OutFile '%~dp0ONDA-TV.apk'"
)
set ADB="%~dp0platform-tools\adb.exe"
%ADB% connect %TVIP%:5555
echo   If the TV shows "Allow USB debugging?", choose "Always allow" and press OK.
timeout /t 8 >nul
%ADB% -s %TVIP%:5555 install -r "%~dp0ONDA-TV.apk"
if errorlevel 1 (
  echo   Install failed.
  pause
  goto :eof
)
REM keep the accessibility services that are already enabled on the TV
set CUR=
for /f "delims=" %%s in ('%ADB% -s %TVIP%:5555 shell settings get secure enabled_accessibility_services') do set CUR=%%s
if "%CUR%"=="null" set CUR=
echo %CUR% | findstr /c:"%SVC%" >nul && (set NEW=%CUR%) || (if defined CUR (set NEW=%CUR%:%SVC%) else (set NEW=%SVC%))
%ADB% -s %TVIP%:5555 shell cmd appops set %PKG% SYSTEM_ALERT_WINDOW allow
REM TCL only: lets the app start by itself after a power cycle (ignored elsewhere)
%ADB% -s %TVIP%:5555 shell "cmd appops set %PKG% AUTO_START allow; cmd appops write-settings" >nul 2>&1
%ADB% -s %TVIP%:5555 shell settings put secure enabled_accessibility_services %NEW%
%ADB% -s %TVIP%:5555 shell settings put secure accessibility_enabled 1
%ADB% -s %TVIP%:5555 shell am start -n %PKG%/.HomeActivity >nul
echo   Done. Press Home on the remote: ONDA TV opens.
pause
