@echo off
REM Lanceur Caisse Shawarma +213 : heap plafonne 512 Mo (PC i3 / 4 Go RAM), 100 % hors ligne.
cd /d "%~dp0"
start "" /min "%~dp0runtime\bin\javaw.exe" -Xmx512m ^
  --module-path "%~dp0runtime\lib" --add-modules javafx.controls ^
  -cp "%~dp0caisse.jar;%~dp0lib\sqlite-jdbc.jar" dz.shawarma.caisse.Launcher
