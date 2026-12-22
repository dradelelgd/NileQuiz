@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"
set "VER=2"
title Family Quiz v%VER% - build APK
echo.
echo   ===== Family Quiz v%VER% =====
echo.
rem ---------- borrow the Gradle wrapper + signing key from NileHome ----------
set "NH=%~dp0..\..\nilehome launcher\NileHome-v1.1-source\NileHome-v1.1"
if not exist gradlew.bat copy /y "%NH%\gradlew.bat" . >nul
if not exist gradlew copy /y "%NH%\gradlew" . >nul
if not exist gradle\wrapper\gradle-wrapper.jar robocopy "%NH%\gradle" "gradle" /E /NFL /NDL /NJH /NJS /NP >nul
if not exist nilehome.jks copy /y "%NH%\nilehome.jks" . >nul
if not exist gradlew.bat ( echo   NileHome folder not found - cannot borrow Gradle. & pause & exit /b 1 )

set "SDK="
if defined ANDROID_HOME if exist "%ANDROID_HOME%\platforms" set "SDK=%ANDROID_HOME%"
if not defined SDK if exist "%LOCALAPPDATA%\Android\Sdk\platforms" set "SDK=%LOCALAPPDATA%\Android\Sdk"
if not defined SDK ( echo   Android SDK not found. & pause & exit /b 1 )
set "JH="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JH=%JAVA_HOME%"
if not defined JH if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JH=%ProgramFiles%\Android\Android Studio\jbr"
if not defined JH for /d %%J in ("%ProgramFiles%\Eclipse Adoptium\jdk-*" "%ProgramFiles%\Java\jdk-*" "%ProgramFiles%\Microsoft\jdk-*") do set "JH=%%~J"
if not defined JH ( echo   Java not found. & pause & exit /b 1 )
set "JAVA_HOME=%JH%"

set "BT=%TEMP%\NileQuizBuild"
robocopy "%CD%" "%BT%" /MIR /XD build .gradle out /XF local.properties *.zip /NFL /NDL /NJH /NJS /NP >nul
set "P=%SDK:\=\\%"
set "P=!P::=\:!"
> "%BT%\local.properties" echo sdk.dir=!P!
if not exist out mkdir out
set "OUTDIR=%CD%\out"
pushd "%BT%"
call gradlew.bat assembleRelease
if errorlevel 1 ( popd & echo. & echo   BUILD FAILED - take a photo of this window. & pause & exit /b 1 )
copy /y app\build\outputs\apk\release\app-release.apk "%OUTDIR%\NileQuiz-v%VER%.apk" >nul
popd
echo.
echo   OK:  out\NileQuiz-v%VER%.apk
echo.
pause
