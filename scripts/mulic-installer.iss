; Mulic Desktop Windows Installer (Inno Setup 6)
; Prompts for install mode: All Users (Program Files, UAC) or Current User (%LOCALAPPDATA%\Programs\Mulic).
; Silent in-app updates invoke:
;   Mulic-Setup-Windows.exe /VERYSILENT /SUPPRESSMSGBOXES /NORESTART /CLOSEAPPLICATIONS /SP- /relaunch=1

#ifndef MyAppVersion
  #define MyAppVersion "0.0.0"
#endif
#ifndef MySourceDir
  #define MySourceDir "..\dist\mulic-stage"
#endif
#ifndef MyOutputDir
  #define MyOutputDir "..\dist"
#endif
#ifndef MyIconFile
  #define MyIconFile "..\desktopApp\src\desktopMain\resources\logo.ico"
#endif

[Setup]
AppId={{8F6D3C2A-9B4E-4A71-B81D-5E2C4F90A1E3}
AppName=Mulic
AppVersion={#MyAppVersion}
AppVerName=Mulic {#MyAppVersion}
AppPublisher=K0UM0RI
AppPublisherURL=https://k0um0ri.github.io/mulic/
AppSupportURL=https://github.com/K0UM0RI/mulic/issues
AppUpdatesURL=https://github.com/K0UM0RI/mulic/releases
DefaultDirName={autopf}\Mulic
DefaultGroupName=Mulic
DisableProgramGroupPage=yes
PrivilegesRequired=admin
PrivilegesRequiredOverridesAllowed=dialog commandline
UsePreviousPrivileges=yes
OutputDir={#MyOutputDir}
OutputBaseFilename=Mulic-Setup-Windows
SetupIconFile={#MyIconFile}
UninstallDisplayIcon={app}\Mulic.exe
UninstallDisplayName=Mulic
Compression=lzma2/fast
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=force
RestartApplications=no

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Files]
Source: "{#MySourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\Mulic"; Filename: "{app}\Mulic.exe"
Name: "{autodesktop}\Mulic"; Filename: "{app}\Mulic.exe"; Tasks: desktopicon

[Registry]
Root: HKA; Subkey: "Software\Mulic\Desktop"; ValueType: string; ValueName: "InstallLocation"; ValueData: "{app}"; Flags: uninsdeletekey
Root: HKA; Subkey: "Software\Mulic\Desktop"; ValueType: string; ValueName: "Version"; ValueData: "{#MyAppVersion}"

[Run]
Filename: "{app}\Mulic.exe"; Description: "{cm:LaunchProgram,Mulic}"; Flags: nowait postinstall skipifsilent runasoriginaluser
Filename: "{app}\Mulic.exe"; Flags: nowait skipifnotsilent runasoriginaluser; Check: ShouldRelaunchAfterSilentUpdate

[Code]
function ShouldRelaunchAfterSilentUpdate: Boolean;
begin
  Result := ExpandConstant('{param:relaunch|0}') = '1';
end;
