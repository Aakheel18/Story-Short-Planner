@echo off
cd /d "%~dp0"
where javac >nul 2>nul
if errorlevel 1 (
  echo ERROR: javac not found. Install a JDK 17 or newer from https://adoptium.net and reopen this window.
  pause
  exit /b 1
)
if not exist out mkdir out
javac -encoding UTF-8 -d out src\*.java
if errorlevel 1 (
  echo COMPILE FAILED. Copy the error above and send it to me.
  pause
  exit /b 1
)
echo Compiled OK. Starting server...
java -cp out Main
pause
