@echo off
REM ============================================================
REM  Caisse Shawarma +213 V2 - construction Windows (phase 1)
REM  A lancer sur un PC Windows avec :
REM    - JDK 11 (JAVA_HOME defini)
REM    - OpenJFX 17 SDK Windows x64 (JAVAFX_HOME defini)
REM    - Inno Setup 6 (pour l'installeur final)
REM  Produit : dist\caisse.jar + installeur universel 32/64 bits
REM ============================================================
setlocal
cd /d "%~dp0.."
if "%JAVA_HOME%"=="" (echo JAVA_HOME non defini & exit /b 1)
if "%JAVAFX_HOME%"=="" set JAVAFX_HOME=C:\javafx-sdk-17

if not exist classes mkdir classes
if not exist dist mkdir dist
"%JAVA_HOME%\bin\javac" -encoding UTF-8 --module-path "%JAVAFX_HOME%\lib" --add-modules javafx.controls ^
  -cp lib\sqlite-jdbc.jar -d classes src\main\java\dz\shawarma\caisse\*.java
if errorlevel 1 exit /b 1
xcopy /e /i /y src\main\resources classes >nul
echo Main-Class: dz.shawarma.caisse.Launcher> %TEMP%\caisse-manifest.mf
"%JAVA_HOME%\bin\jar" cfm dist\caisse.jar %TEMP%\caisse-manifest.mf -C classes .
if errorlevel 1 exit /b 1
echo JAR OK : dist\caisse.jar

REM --- Runtimes embarques (a preparer une fois, voir README) ---
REM packaging\runtime64\  : image jlink JDK 11 x64 + JavaFX 17 x64
REM packaging\runtime32\  : JDK 11 x86 "Full" avec JavaFX integre (Liberica/Zulu FX)
if not exist packaging\runtime64\bin\java.exe echo ATTENTION: packaging\runtime64 absent - installeur incomplet
if not exist packaging\runtime32\bin\java.exe echo ATTENTION: packaging\runtime32 absent - installeur incomplet

where iscc >nul 2>nul
if errorlevel 1 (echo Inno Setup (iscc) introuvable : installeur non genere & exit /b 0)
iscc packaging\installer.iss
echo Installeur genere dans packaging\Output\
endlocal
