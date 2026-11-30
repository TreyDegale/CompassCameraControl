@echo off
rem Double-click to start RuneLite with this folder's build of Compass Camera Control.
rem Uses Java 11 from Eclipse Temurin, so it works even if a newer Java is the default.
setlocal
title Compass Camera Control - Dev Client
cd /d "%~dp0"

set "JDK11="
for /d %%D in ("%ProgramFiles%\Eclipse Adoptium\jdk-11*") do set "JDK11=%%~fD"
if not defined JDK11 goto :nojava

set "JAVA_HOME=%JDK11%"
set "PATH=%JAVA_HOME%\bin;%PATH%"

if not exist "%USERPROFILE%\.runelite\credentials.properties" (
	echo Note: no saved Jagex login was found, so the client may not be able to sign in.
	echo Save it once with RuneLite configure and --insecure-write-credentials.
	echo.
)

echo Using Java: %JAVA_HOME%
echo Starting RuneLite with your Compass Camera Control build...
echo The first start can take a few minutes. Keep this window open while you play.
echo.
call gradlew.bat runPlugin
if errorlevel 1 goto :failed
goto :eof

:nojava
echo Could not find Java 11 in "%ProgramFiles%\Eclipse Adoptium".
echo Install Temurin 11 from https://adoptium.net/temurin/releases/?version=11
echo.
pause
exit /b 1

:failed
echo.
echo Something went wrong - see the messages above.
pause
exit /b 1
