; Caisse Shawarma +213 V2 — installeur universel Windows 7/10, 32 et 64 bits
; Inno Setup 6. Detecte l'architecture et installe le runtime Java correspondant.
; Les donnees (%ProgramData%\Shawarma213\Caisse) ne sont JAMAIS touchees :
; elles survivent a la desinstallation.
; Prerequis avant compilation (sur PC Windows) :
;   dist\caisse.jar, lib\sqlite-jdbc.jar,
;   packaging\runtime64\ (jlink JDK 11 x64 + JavaFX 17), packaging\runtime32\ (JDK 11 x86 Full + JavaFX)

#define AppName "Caisse Shawarma +213"
#define AppVersion "2.0-phase1"
#define AppPublisher "Shawarma +213"

[Setup]
AppId={{8F3A2C41-2130-4A00-9000-SHAWARMA213V2}
AppName={#AppName}
AppVersion={#AppVersion}
AppPublisher={#AppPublisher}
DefaultDirName={autopf}\Shawarma213\Caisse
DefaultGroupName={#AppName}
DisableProgramGroupPage=yes
OutputDir=Output
OutputBaseFilename=Caisse-Shawarma-213-Setup
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
SetupIconFile=caisse.ico
UninstallDisplayIcon={app}\caisse.ico
; Windows 7 minimum
MinVersion=6.1
ArchitecturesAllowed=x86 x64
ArchitecturesInstallIn64BitMode=x64

[Languages]
Name: "french"; MessagesFile: "compiler:Languages\French.isl"

[Tasks]
Name: "desktopicon"; Description: "Créer un raccourci sur le Bureau"; GroupDescription: "Raccourcis :"

[Files]
Source: "..\dist\caisse.jar"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\lib\sqlite-jdbc.jar"; DestDir: "{app}\lib"; Flags: ignoreversion
; Runtime 64 bits uniquement sur Windows 64 bits
Source: "runtime64\*"; DestDir: "{app}\runtime"; Flags: ignoreversion recursesubdirs createallsubdirs; Check: Is64BitInstallMode
; Runtime 32 bits uniquement sur Windows 32 bits
Source: "runtime32\*"; DestDir: "{app}\runtime"; Flags: ignoreversion recursesubdirs createallsubdirs; Check: not Is64BitInstallMode
Source: "lancer-caisse.bat"; DestDir: "{app}"; Flags: ignoreversion
Source: "caisse.ico"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{group}\{#AppName}"; Filename: "{app}\lancer-caisse.bat"; WorkingDir: "{app}"; IconFilename: "{app}\caisse.ico"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\lancer-caisse.bat"; WorkingDir: "{app}"; IconFilename: "{app}\caisse.ico"; Tasks: desktopicon

[Run]
Filename: "{app}\lancer-caisse.bat"; Description: "Lancer {#AppName}"; Flags: nowait postinstall skipifsilent

; Aucune section [UninstallDelete] sur %ProgramData% : les donnees sont conservees.
