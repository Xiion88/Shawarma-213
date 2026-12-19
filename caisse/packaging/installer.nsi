; Caisse Shawarma +213 V2.3 - installeur universel Windows 32/64 bits (NSIS)
; Construit depuis Linux avec makensis. Runtime Java 11 + JavaFX embarque (hors ligne).
; Les donnees (%ProgramData%\Shawarma213\Caisse) ne sont JAMAIS touchees.

Unicode True
RequestExecutionLevel admin
SetCompressor /SOLID lzma

!include "MUI2.nsh"
!include "x64.nsh"
!include "LogicLib.nsh"

Name "Caisse Shawarma +213"
OutFile "..\..\Caisse-Shawarma-213-Setup.exe"
InstallDir "$PROGRAMFILES\Shawarma213\Caisse"
InstallDirRegKey HKLM "Software\Shawarma213\Caisse" "InstallDir"
BrandingText "SHAWARMA +213 - ORIGINAL TASTE"

!define MUI_ICON "caisse.ico"
!define MUI_UNICON "caisse.ico"
!define MUI_ABORTWARNING

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN "$INSTDIR\lancer-caisse.bat"
!define MUI_FINISHPAGE_RUN_TEXT "Lancer la caisse maintenant"
!insertmacro MUI_PAGE_FINISH

!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_UNPAGE_FINISH

!insertmacro MUI_LANGUAGE "French"

VIProductVersion "2.3.0.0"
VIAddVersionKey "ProductName" "Caisse Shawarma +213"
VIAddVersionKey "CompanyName" "SHAWARMA +213"
VIAddVersionKey "FileDescription" "Installeur Caisse Shawarma +213 (Windows 7/10, 32 et 64 bits, hors ligne)"
VIAddVersionKey "FileVersion" "2.3.0.0"
VIAddVersionKey "ProductVersion" "2.3.0.0"
VIAddVersionKey "InternalName" "Caisse-Shawarma-213-Setup"
VIAddVersionKey "OriginalFilename" "Caisse-Shawarma-213-Setup.exe"
VIAddVersionKey "LegalCopyright" "Copyright (c) 2026 SHAWARMA +213"

Section "Caisse Shawarma +213" SecMain
  SetOutPath "$INSTDIR"
  ; Application
  File "..\dist\caisse.jar"
  File "lancer-caisse.bat"
  File "caisse.ico"
  SetOutPath "$INSTDIR\lib"
  File "..\lib\sqlite-jdbc.jar"

  ; Runtime Java selon l'architecture de Windows
  ${If} ${RunningX64}
    DetailPrint "Windows 64 bits detecte : runtime 64 bits"
    SetOutPath "$INSTDIR\runtime"
    File /r "..\..\tools\runtime64\*.*"
  ${Else}
    DetailPrint "Windows 32 bits detecte : runtime 32 bits"
    SetOutPath "$INSTDIR\runtime"
    File /r "..\..\tools\runtime32\*.*"
  ${EndIf}

  ; Raccourcis
  SetOutPath "$INSTDIR"
  CreateShortcut "$DESKTOP\Caisse Shawarma +213.lnk" "$INSTDIR\lancer-caisse.bat" "" "$INSTDIR\caisse.ico"
  CreateDirectory "$SMPROGRAMS\Shawarma +213"
  CreateShortcut "$SMPROGRAMS\Shawarma +213\Caisse Shawarma +213.lnk" "$INSTDIR\lancer-caisse.bat" "" "$INSTDIR\caisse.ico"
  CreateShortcut "$SMPROGRAMS\Shawarma +213\Desinstaller la caisse.lnk" "$INSTDIR\Desinstaller.exe"

  ; Dossier de donnees : cree par l'installeur (admin) mais ouvert en
  ; modification au groupe Utilisateurs, sinon SQLite echoue en
  ; SQLITE_READONLY quand la caisse tourne sans elevation (PIN, ventes...).
  SetShellVarContext all
  CreateDirectory "$APPDATA\Shawarma213\Caisse"
  ExecWait 'icacls "$APPDATA\Shawarma213" /grant *S-1-5-32-545:(OI)(CI)M /T /C'
  SetShellVarContext current

  ; Desinstalleur + registre
  WriteUninstaller "$INSTDIR\Desinstaller.exe"
  WriteRegStr HKLM "Software\Shawarma213\Caisse" "InstallDir" "$INSTDIR"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Shawarma213Caisse" "DisplayName" "Caisse Shawarma +213"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Shawarma213Caisse" "UninstallString" "$\"$INSTDIR\Desinstaller.exe$\""
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Shawarma213Caisse" "DisplayIcon" "$INSTDIR\caisse.ico"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Shawarma213Caisse" "Publisher" "Shawarma +213"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Shawarma213Caisse" "DisplayVersion" "2.3"
SectionEnd

Section "Uninstall"
  ; Supprime le programme uniquement. Les donnees dans
  ; %ProgramData%\Shawarma213\Caisse sont conservees volontairement.
  RMDir /r "$INSTDIR\runtime"
  RMDir /r "$INSTDIR\lib"
  Delete "$INSTDIR\caisse.jar"
  Delete "$INSTDIR\lancer-caisse.bat"
  Delete "$INSTDIR\caisse.ico"
  Delete "$INSTDIR\Desinstaller.exe"
  RMDir "$INSTDIR"
  Delete "$DESKTOP\Caisse Shawarma +213.lnk"
  RMDir /r "$SMPROGRAMS\Shawarma +213"
  DeleteRegKey HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Shawarma213Caisse"
  DeleteRegKey HKLM "Software\Shawarma213\Caisse"
SectionEnd
