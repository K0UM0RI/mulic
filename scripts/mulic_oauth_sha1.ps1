<#
.SYNOPSIS
    Prints Android Debug and Release SHA-1 / SHA-256 fingerprints for Mulic (com.koumori.mulic).
.DESCRIPTION
    Local helper script for configuring Google Drive App Data sync on Android (com.koumori.mulic).
    Reads the local debug keystore (%USERPROFILE%\.android\debug.keystore) and androidApp\key.properties
    release keystore (when present) and prints ONLY SHA1 and SHA256 fingerprints — never passwords or secrets.
#>

param(
    [switch]$DebugOnly
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$keyPropsPath = Join-Path $repoRoot "androidApp\key.properties"
$debugKeystore = Join-Path $env:USERPROFILE ".android\debug.keystore"

function Find-Keytool {
    $cmd = Get-Command keytool -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }

    $candidates = New-Object System.Collections.ArrayList
    if (-not [string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
        [void]$candidates.Add((Join-Path $env:JAVA_HOME "bin\keytool.exe"))
    }

    $searchRoots = @(
        "C:\Program Files\Java",
        "C:\Program Files\Eclipse Adoptium",
        "C:\Program Files\Microsoft",
        "C:\Program Files\Android\Android Studio"
    )
    foreach ($root in $searchRoots) {
        if (Test-Path $root) {
            $found = Get-ChildItem -Path $root -Recurse -Filter "keytool.exe" -File -ErrorAction SilentlyContinue |
                Sort-Object FullName -Descending |
                Select-Object -First 1
            if ($found) {
                [void]$candidates.Add($found.FullName)
            }
        }
    }

    foreach ($candidate in $candidates) {
        if (Test-Path $candidate) { return $candidate }
    }
    return $null
}

function Read-PropertiesFile {
    param([string]$Path)
    $map = @{}
    foreach ($rawLine in Get-Content -Path $Path -Encoding UTF8) {
        $line = $rawLine.Trim()
        if ([string]::IsNullOrWhiteSpace($line) -or $line.StartsWith('#')) {
            continue
        }
        $eqIdx = $line.IndexOf('=')
        if ($eqIdx -lt 1) { continue }
        $key = $line.Substring(0, $eqIdx).Trim()
        $val = $line.Substring($eqIdx + 1).Trim()
        $map[$key] = $val
    }
    return $map
}

function Show-KeystoreFingerprints {
    param(
        [string]$Label,
        [string]$KeytoolExe,
        [string]$KeystorePath,
        [string]$Alias,
        [string]$StorePass
    )

    Write-Host "`n[$Label]" -ForegroundColor Cyan
    if (-not (Test-Path $KeystorePath)) {
        Write-Host "  Keystore not found: $KeystorePath (skipping)." -ForegroundColor Yellow
        return $false
    }

    $prevEAP = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $certBytes = & $KeytoolExe -list -v -keystore $KeystorePath -alias $Alias -storepass $StorePass 2>&1
        $exitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevEAP
    }

    if ($exitCode -ne 0) {
        Write-Host "  Failed to read certificate fingerprints for alias '$Alias'." -ForegroundColor Red
        return $false
    }

    $sha1 = ""
    $sha256 = ""
    foreach ($line in $certBytes) {
        $text = "$line".Trim()
        if ($text -match '^SHA1:\s*(.+)$') { $sha1 = $Matches[1].Trim() }
        if ($text -match '^SHA256:\s*(.+)$') { $sha256 = $Matches[1].Trim() }
    }

    if (-not [string]::IsNullOrWhiteSpace($sha1)) {
        Write-Host "  SHA1:   $sha1" -ForegroundColor Green
    }
    if (-not [string]::IsNullOrWhiteSpace($sha256)) {
        Write-Host "  SHA256: $sha256" -ForegroundColor Green
    }
    return (-not [string]::IsNullOrWhiteSpace($sha1))
}

Write-Host "=== Mulic OAuth SHA-1 Fingerprints (com.koumori.mulic) ===" -ForegroundColor White

$keytoolExe = Find-Keytool
if (-not $keytoolExe) {
    Write-Error "keytool.exe not found. Install a JDK or Android Studio, or set JAVA_HOME."
    exit 1
}

[void](Show-KeystoreFingerprints `
    -Label "Debug Keystore (com.koumori.mulic.debug)" `
    -KeytoolExe $keytoolExe `
    -KeystorePath $debugKeystore `
    -Alias "androiddebugkey" `
    -StorePass "android")

if (-not $DebugOnly) {
    if (Test-Path $keyPropsPath) {
        $props = Read-PropertiesFile -Path $keyPropsPath
        $storeFile = [string]$props["storeFile"]
        $storePass = [string]$props["storePassword"]
        $alias = [string]$props["keyAlias"]

        if (-not [string]::IsNullOrWhiteSpace($storeFile) -and -not [string]::IsNullOrWhiteSpace($storePass) -and -not [string]::IsNullOrWhiteSpace($alias)) {
            if (-not [System.IO.Path]::IsPathRooted($storeFile)) {
                $storeFile = Join-Path (Join-Path $repoRoot "androidApp") $storeFile
            }
            [void](Show-KeystoreFingerprints `
                -Label "Release Keystore (com.koumori.mulic)" `
                -KeytoolExe $keytoolExe `
                -KeystorePath $storeFile `
                -Alias $alias `
                -StorePass $storePass)
        } else {
            Write-Host "`n[Release Keystore (com.koumori.mulic)]" -ForegroundColor Cyan
            Write-Host "  androidApp\key.properties is missing storeFile, storePassword, or keyAlias (skipping)." -ForegroundColor Yellow
        }
    } else {
        Write-Host "`n[Release Keystore (com.koumori.mulic)]" -ForegroundColor Cyan
        Write-Host "  androidApp\key.properties not found (skipping)." -ForegroundColor Yellow
    }
}
