@echo off
REM ONDA - installer for Android TV / Google TV from a Windows PC (adb over Wi-Fi)
REM (c) 2026 Alen Henjas - GPL-3.0
setlocal
title ONDA installer
echo.
echo   ONDA - installer for Android TV / Google TV
echo   -------------------------------------------
echo   On the TV: Settings ^> System ^> About ^> tap "Android TV OS build" 7 times,
echo   then Settings ^> System ^> Developer options ^> enable "USB debugging".
echo.
set /p TVIP=  TV IP address (Settings ^> Network ^> your Wi-Fi): 
if "%TVIP%"=="" goto :eof

if not exist "%~dp0platform-tools\adb.exe" (
  echo   Downloading Android platform-tools from Google...
  powershell -NoProfile -Command "Invoke-WebRequest https://dl.google.com/android/repository/platform-tools-latest-windows.zip -OutFile '%TEMP%\pt.zip'; Expand-Archive -Force '%TEMP%\pt.zip' '%~dp0'"
)
if not exist "%~dp0ONDA.apk" (
  echo   Downloading the latest ONDA release...
  powershell -NoProfile -Command "Invoke-WebRequest https://github.com/alenhenjas/onda-tv/releases/latest/download/ONDA.apk -OutFile '%~dp0ONDA.apk'"
)
set ADB="%~dp0platform-tools\adb.exe"
%ADB% connect %TVIP%:5555
echo   If the TV shows "Allow USB debugging?", choose "Always allow" and press OK.
timeout /t 8 >nul
%ADB% -s %TVIP%:5555 install -r "%~dp0ONDA.apk"
if errorlevel 1 (
  echo   Install failed. If an older ONDA build signed with another key is installed,
  echo   uninstall it first:  adb uninstall com.onda.tv
) else (
  %ADB% -s %TVIP%:5555 shell monkey -p com.onda.tv -c android.intent.category.LEANBACK_LAUNCHER 1 >nul
  echo   Done. ONDA is open on your TV.
)
pause
