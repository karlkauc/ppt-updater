@echo off
rem PPT Updater fuer Windows bauen: Programmverzeichnis mit EXE, Portable-ZIP und (mit WiX 3) MSI.
rem Doppelklick oder in der Eingabeaufforderung: bauen-windows.bat
setlocal
cd /d "%~dp0"
call gradlew.bat :ppt-updater-ui:packageWindows
if errorlevel 1 (
  echo.
  echo Bauen fehlgeschlagen.
  pause
  exit /b 1
)
echo.
echo Fertig. Ergebnis im Ordner ppt-updater-ui\build\jpackage
if "%1"=="--ohne-explorer" exit /b 0
start "" explorer "ppt-updater-ui\build\jpackage"
pause
