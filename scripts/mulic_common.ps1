# mulic_common.ps1
# Shared Windows PowerShell 5.1 helpers for Mulic's upstream sync and release pipeline.

Set-StrictMode -Version Latest

function Resolve-MulicGitExe {
    $fallback = "C:\Program Files\Git\cmd\git.exe"
    if (Test-Path $fallback) {
        $gitDir = Split-Path -Parent $fallback
        if ($env:PATH -notlike "*$gitDir*") {
            $env:PATH = "$gitDir;$env:PATH"
        }
        return $fallback
    }
    $cmd = Get-Command git -ErrorAction SilentlyContinue
    if ($cmd -and -not [string]::IsNullOrWhiteSpace($cmd.Source)) {
        return $cmd.Source
    }
    throw "git.exe not found. Install Git for Windows or add git.exe to PATH."
}

function Resolve-MulicGhExe {
    $fallback = "C:\Program Files\GitHub CLI\gh.exe"
    if (Test-Path $fallback) {
        return $fallback
    }
    $cmd = Get-Command gh -ErrorAction SilentlyContinue
    if ($cmd -and -not [string]::IsNullOrWhiteSpace($cmd.Source)) {
        return $cmd.Source
    }
    throw "gh.exe not found. Install GitHub CLI or add gh.exe to PATH."
}

function Resolve-MulicKeytoolExe {
    $candidates = @(
        "C:\Program Files\Java\jdk-17\bin\keytool.exe",
        "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"
    )
    foreach ($candidate in $candidates) {
        if (Test-Path $candidate) {
            return $candidate
        }
    }
    $cmd = Get-Command keytool -ErrorAction SilentlyContinue
    if ($cmd -and -not [string]::IsNullOrWhiteSpace($cmd.Source)) {
        return $cmd.Source
    }
    $roots = @("C:\Program Files\Eclipse Adoptium", "C:\Program Files\Java", "C:\Program Files\Microsoft")
    foreach ($root in $roots) {
        if (Test-Path $root) {
            $found = Get-ChildItem -Path $root -Recurse -Filter "keytool.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
            if ($null -ne $found) {
                return $found.FullName
            }
        }
    }
    throw "keytool.exe not found. Install a JDK or Android Studio."
}

function Get-MulicRepoRoot {
    param([string]$ScriptsDir = $PSScriptRoot)
    return (Split-Path -Parent $ScriptsDir)
}

function Write-MulicUtf8NoBom {
    param(
        [Parameter(Mandatory = $true)][string]$Path,
        [Parameter(Mandatory = $true)][string]$Content
    )
    $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($Path, $Content, $utf8NoBom)
}

function Get-MulicCurrentVersion {
    param([Parameter(Mandatory = $true)][string]$RepoRoot)
    $gradleProps = Join-Path $RepoRoot "gradle.properties"
    if (-not (Test-Path $gradleProps)) {
        throw "gradle.properties not found at $gradleProps"
    }
    foreach ($line in Get-Content -Path $gradleProps -Encoding UTF8) {
        if ($line -match '^appVersion=(.+)$') {
            return $Matches[1].Trim()
        }
    }
    throw "appVersion entry not found in $gradleProps"
}

function Test-MulicSemver {
    param([Parameter(Mandatory = $true)][string]$Version)
    return ($Version -match '^\d+\.\d+\.\d+(-[A-Za-z0-9._-]+)?$')
}

function Step-MulicVersion {
    param(
        [Parameter(Mandatory = $true)][string]$CurrentVersion,
        [switch]$BumpPatch,
        [switch]$BumpMinor,
        [string]$TargetVersion = ""
    )
    if (-not [string]::IsNullOrWhiteSpace($TargetVersion)) {
        $clean = $TargetVersion.Trim().TrimStart('v')
        if (-not (Test-MulicSemver -Version $clean)) {
            throw "Invalid target semver version: '$TargetVersion'"
        }
        return $clean
    }
    if (-not $BumpPatch -and -not $BumpMinor) {
        return $CurrentVersion
    }
    if ($CurrentVersion -notmatch '^(\d+)\.(\d+)\.(\d+)(?:-([A-Za-z0-9._-]+))?$') {
        throw "Current version '$CurrentVersion' is not valid semver."
    }
    $major = [int]$Matches[1]
    $minor = [int]$Matches[2]
    $patch = [int]$Matches[3]
    if ($BumpMinor) {
        return "$major.$($minor + 1).0"
    }
    return "$major.$minor.$($patch + 1)"
}

function Compare-MulicVersion {
    param(
        [Parameter(Mandatory = $true)][string]$Left,
        [Parameter(Mandatory = $true)][string]$Right
    )
    $lClean = ($Left.Trim().TrimStart('v') -split '-')[0]
    $rClean = ($Right.Trim().TrimStart('v') -split '-')[0]
    $lParts = $lClean -split '\.'
    $rParts = $rClean -split '\.'
    for ($i = 0; $i -lt 3; $i++) {
        $lv = if ($i -lt $lParts.Count) { [int]$lParts[$i] } else { 0 }
        $rv = if ($i -lt $rParts.Count) { [int]$rParts[$i] } else { 0 }
        if ($lv -lt $rv) { return -1 }
        if ($lv -gt $rv) { return 1 }
    }
    return 0
}

function Test-MulicPowerShellSyntax {
    param([Parameter(Mandatory = $true)][string]$RepoRoot)
    $scriptsDir = Join-Path $RepoRoot "scripts"
    $files = Get-ChildItem -Path $scriptsDir -Filter "mulic_*.ps1" -File
    foreach ($file in $files) {
        $tokens = $null
        $errors = $null
        [void][System.Management.Automation.Language.Parser]::ParseFile($file.FullName, [ref]$tokens, [ref]$errors)
        if ($null -ne $errors -and $errors.Count -gt 0) {
            $first = $errors[0]
            throw "PowerShell syntax error in $($file.Name) line $($first.Extent.StartLineNumber): $($first.Message)"
        }
    }
    return $files.Count
}

function Test-MulicStringsXml {
    param([Parameter(Mandatory = $true)][string]$RepoRoot)
    $xmlPath = Join-Path $RepoRoot "shared\src\commonMain\composeResources\values\strings.xml"
    if (-not (Test-Path $xmlPath)) {
        throw "strings.xml not found at $xmlPath"
    }
    $raw = Get-Content -Path $xmlPath -Raw -Encoding UTF8
    $doc = [xml]$raw
    $nodes = $doc.SelectNodes("/resources/string")
    $badKeys = New-Object System.Collections.Generic.List[string]
    foreach ($node in $nodes) {
        $name = $node.GetAttribute("name")
        if ($name -like "mulic_*" -and $node.InnerText.Contains("\'")) {
            [void]$badKeys.Add($name)
        }
    }
    if ($badKeys.Count -gt 0) {
        throw "Escaped apostrophe (\') found in mulic_* strings (use plain ' instead): $($badKeys -join ', ')"
    }
    return $nodes.Count
}

function Test-MulicPreFlight {
    param(
        [Parameter(Mandatory = $true)][string]$RepoRoot,
        [switch]$AllowAnyBranch,
        [switch]$AllowDirty
    )
    $git = Resolve-MulicGitExe
    $branch = (& $git -C $RepoRoot branch --show-current).Trim()
    if (-not $AllowAnyBranch -and $branch -ne "mulic") {
        throw "Expected branch 'mulic', but currently on '$branch'."
    }

    if (-not $AllowDirty) {
        $status = @(& $git -C $RepoRoot status --short)
        if ($status.Count -gt 0) {
            throw "Working tree is not clean:`n$($status -join "`n")"
        }
    }

    & $git -C $RepoRoot diff --check
    if ($LASTEXITCODE -ne 0) {
        throw "git diff --check reported whitespace or conflict marker errors."
    }

    $stringCount = Test-MulicStringsXml -RepoRoot $RepoRoot
    $scriptCount = Test-MulicPowerShellSyntax -RepoRoot $RepoRoot

    foreach ($secretRel in @("androidApp/mulic-release.jks", "androidApp/key.properties")) {
        $secretFull = Join-Path $RepoRoot ($secretRel -replace '/', '\')
        if (Test-Path $secretFull) {
            $null = & $git -C $RepoRoot check-ignore $secretRel 2>$null
            if ($LASTEXITCODE -ne 0) {
                throw "Security guard failed: $secretRel exists on disk and is NOT git-ignored!"
            }
        }
    }

    return [PSCustomObject]@{
        Branch      = $branch
        StringKeys  = $stringCount
        ScriptFiles = $scriptCount
    }
}

function Update-MulicVersionFiles {
    param(
        [Parameter(Mandatory = $true)][string]$RepoRoot,
        [Parameter(Mandatory = $true)][string]$OldVersion,
        [Parameter(Mandatory = $true)][string]$NewVersion,
        [switch]$DryRun
    )
    $changedFiles = New-Object System.Collections.Generic.List[string]
    $targets = @(
        @{
            Rel     = "gradle.properties"
            Pattern = "(?m)^appVersion=$([regex]::Escape($OldVersion))\r?$"
            Replace = "appVersion=$NewVersion"
        },
        @{
            Rel     = "docs/index.html"
            Pattern = "v$([regex]::Escape($OldVersion))"
            Replace = "v$NewVersion"
        },
        @{
            Rel     = "docs/privacy.html"
            Pattern = "Current Version: v$([regex]::Escape($OldVersion))"
            Replace = "Current Version: v$NewVersion"
        },
        @{
            Rel     = "docs/terms.html"
            Pattern = "Current Version: v$([regex]::Escape($OldVersion))"
            Replace = "Current Version: v$NewVersion"
        },
        @{
            Rel     = "MULIC.md"
            Pattern = "v$([regex]::Escape($OldVersion))"
            Replace = "v$NewVersion"
        }
    )

    foreach ($target in $targets) {
        $fullPath = Join-Path $RepoRoot ($target.Rel -replace '/', '\')
        if (-not (Test-Path $fullPath)) {
            continue
        }
        $content = [System.IO.File]::ReadAllText($fullPath, [System.Text.Encoding]::UTF8)
        $updated = [regex]::Replace($content, $target.Pattern, $target.Replace)
        if ($updated -ne $content) {
            if (-not $DryRun) {
                Write-MulicUtf8NoBom -Path $fullPath -Content $updated
            }
            [void]$changedFiles.Add($target.Rel)
        }
    }
    return @($changedFiles)
}

function Get-MulicChangelogSinceLastTag {
    param([Parameter(Mandatory = $true)][string]$RepoRoot)
    $git = Resolve-MulicGitExe
    $prevEAP = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    $lastTag = ""
    try {
        $lastTag = (& $git -C $RepoRoot describe --tags --abbrev=0 --match "v*.*.*" 2>$null)
        if ($LASTEXITCODE -ne 0) {
            $lastTag = ""
        }
    } finally {
        $ErrorActionPreference = $prevEAP
    }
    $lastTag = "$lastTag".Trim()
    $range = if ([string]::IsNullOrWhiteSpace($lastTag)) { "HEAD~10..HEAD" } else { "$lastTag..HEAD" }
    $raw = @(& $git -C $RepoRoot log --no-merges --pretty=format:"- %s" $range 2>$null)
    $filtered = @(
        $raw | Where-Object {
            -not [string]::IsNullOrWhiteSpace($_) -and
            $_ -notmatch '^- chore\(mulic\): bump appVersion' -and
            $_ -notmatch '^- docs\(mulic\): update site and docs for v'
        }
    )
    if ($filtered.Count -eq 0) {
        return "- Maintenance and release updates."
    }
    return ($filtered -join "`n")
}

function Set-MulicGhSecretExact {
    param(
        [Parameter(Mandatory = $true)][string]$GhExe,
        [Parameter(Mandatory = $true)][string]$RepoSlug,
        [Parameter(Mandatory = $true)][string]$Name,
        [Parameter(Mandatory = $true)][string]$Value
    )
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $GhExe
    $psi.Arguments = "secret set $Name --repo $RepoSlug"
    $psi.UseShellExecute = $false
    $psi.RedirectStandardInput = $true
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.CreateNoWindow = $true
    $proc = [System.Diagnostics.Process]::Start($psi)
    $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    $writer = New-Object System.IO.StreamWriter($proc.StandardInput.BaseStream, $utf8NoBom)
    $writer.Write($Value)
    $writer.Flush()
    $writer.Close()
    $stderr = $proc.StandardError.ReadToEnd()
    $proc.WaitForExit()
    if ($proc.ExitCode -ne 0) {
        throw "Failed setting GitHub secret '$Name': $stderr"
    }
}

function Push-MulicGitHubSecrets {
    param(
        [Parameter(Mandatory = $true)][string]$RepoRoot,
        [string]$RepoSlug = "K0UM0RI/mulic"
    )
    $ksPath = Join-Path $RepoRoot "androidApp\mulic-release.jks"
    $propsPath = Join-Path $RepoRoot "androidApp\key.properties"
    if (-not (Test-Path $ksPath)) {
        throw "Release keystore not found at $ksPath"
    }
    if (-not (Test-Path $propsPath)) {
        throw "key.properties not found at $propsPath"
    }

    $gh = Resolve-MulicGhExe
    $props = @{}
    foreach ($line in Get-Content -Path $propsPath -Encoding UTF8) {
        if ($line -match '^([^=]+)=(.*)$') {
            $props[$Matches[1].Trim()] = $Matches[2].Trim()
        }
    }
    foreach ($requiredKey in @("storePassword", "keyAlias", "keyPassword")) {
        if (-not $props.ContainsKey($requiredKey) -or [string]::IsNullOrWhiteSpace($props[$requiredKey])) {
            throw "Missing '$requiredKey' in androidApp\key.properties"
        }
    }

    $b64 = [Convert]::ToBase64String([System.IO.File]::ReadAllBytes($ksPath))
    try {
        Set-MulicGhSecretExact -GhExe $gh -RepoSlug $RepoSlug -Name "KEYSTORE_PATH" -Value $b64
        Set-MulicGhSecretExact -GhExe $gh -RepoSlug $RepoSlug -Name "KEYSTORE_PASSWORD" -Value $props["storePassword"]
        Set-MulicGhSecretExact -GhExe $gh -RepoSlug $RepoSlug -Name "KEY_ALIAS" -Value $props["keyAlias"]
        Set-MulicGhSecretExact -GhExe $gh -RepoSlug $RepoSlug -Name "KEY_PASSWORD" -Value $props["keyPassword"]
    } finally {
        Remove-Variable b64, props -ErrorAction SilentlyContinue
    }
}

function Test-MulicSigningSecretsPresent {
    param([string]$RepoSlug = "K0UM0RI/mulic")
    $gh = Resolve-MulicGhExe
    $required = @("KEYSTORE_PATH", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
    $raw = @(& $gh secret list --repo $RepoSlug)
    if ($LASTEXITCODE -ne 0) {
        throw "Failed listing GitHub Actions secrets for $RepoSlug"
    }
    $existing = @(
        $raw | ForEach-Object { ($_ -split "`t")[0].Trim() } | Where-Object { -not [string]::IsNullOrWhiteSpace($_) }
    )
    $missing = @($required | Where-Object { $_ -notin $existing })
    if ($missing.Count -gt 0) {
        throw "Missing required GitHub Actions secrets on ${RepoSlug}: $($missing -join ', ')"
    }
    return $required
}

function Push-MulicRefs {
    param(
        [Parameter(Mandatory = $true)][string]$RepoRoot,
        [Parameter(Mandatory = $true)][string[]]$Refs,
        [switch]$Force,
        [string]$RepoSlug = "K0UM0RI/mulic"
    )
    $git = Resolve-MulicGitExe
    $gh = Resolve-MulicGhExe
    $pushArgs = @("-C", $RepoRoot, "push")
    if ($Force) {
        $pushArgs += "--force"
    }
    $pushArgs += "origin"
    $pushArgs += $Refs

    & $git @pushArgs
    if ($LASTEXITCODE -eq 0) {
        return
    }

    Write-Host "SSH push failed; retrying over HTTPS via gh credential helper..." -ForegroundColor Yellow
    & $gh auth setup-git | Out-Null
    $httpsArgs = @("-C", $RepoRoot, "push")
    if ($Force) {
        $httpsArgs += "--force"
    }
    $httpsArgs += "https://github.com/$RepoSlug.git"
    $httpsArgs += $Refs
    & $git @httpsArgs
    if ($LASTEXITCODE -ne 0) {
        throw "Failed pushing refs ($($Refs -join ', ')) over both SSH and HTTPS."
    }
}
