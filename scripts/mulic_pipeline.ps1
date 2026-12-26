<#
.SYNOPSIS
    End-to-end Windows release and update pipeline for Mulic (`K0UM0RI/mulic`).
.DESCRIPTION
    Runs structured, verifiable stages:
      Stage 1: Preflight & integrity (branch, clean tree, diff --check, strings.xml, PS syntax, gh auth, secrets)
      Stage 2: Optional upstream sync (`-SyncUpstream`)
      Stage 3: Version bump & two divided commits (`chore(mulic): bump appVersion` + `docs(mulic): update site and docs`)
      Stage 4: Optional signing secret sync (`-SyncSecrets`, zero secret echoing)
      Stage 5: Push `mulic` and either dispatch a test CI build (`-TestBuildOnly`) or push tag `v<X.Y.Z>`
      Stage 6: Watch CI run, apply optional custom release notes, verify published APK and GitHub Pages
#>

param(
    [switch]$CheckOnly,
    [switch]$TestBuildOnly,
    [switch]$SyncUpstream,
    [switch]$BumpPatch,
    [switch]$BumpMinor,
    [string]$Version = "",
    [string]$ReleaseNotes = "",
    [switch]$PreRelease,
    [switch]$SyncSecrets,
    [switch]$ForceTag,
    [switch]$NoWatch,
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"

. (Join-Path $PSScriptRoot "mulic_common.ps1")

$repoRoot = Get-MulicRepoRoot -ScriptsDir $PSScriptRoot
$repoSlug = "K0UM0RI/mulic"
$workflowFile = "mulic-release.yml"
$git = Resolve-MulicGitExe
$gh = Resolve-MulicGhExe

$buildDir = Join-Path $repoRoot "build"
if (-not (Test-Path $buildDir)) {
    New-Item -ItemType Directory -Path $buildDir -Force | Out-Null
}
$logPath = Join-Path $buildDir "mulic_pipeline.log"
if (-not $DryRun) {
    Set-Content -Path $logPath -Value "" -Encoding UTF8
}

function Write-StageLog {
    param(
        [Parameter(Mandatory = $true)][string]$Message,
        [string]$Color = "White"
    )
    $stamp = (Get-Date).ToUniversalTime().ToString("yyyy-MM-ddTHH:mm:ssZ")
    Write-Host $Message -ForegroundColor $Color
    if (-not $DryRun) {
        Add-Content -Path $logPath -Value "[$stamp] $Message" -Encoding UTF8
    }
}

$hasVersionFlag = $BumpPatch -or $BumpMinor -or (-not [string]::IsNullOrWhiteSpace($Version))
if (-not $CheckOnly -and -not $TestBuildOnly -and -not $hasVersionFlag) {
    Write-Host "Specify one action flag:" -ForegroundColor Yellow
    Write-Host "  -CheckOnly                   Run preflight and signing secret checks only"
    Write-Host "  -TestBuildOnly               Push mulic and run CI build without publishing a release"
    Write-Host "  -BumpPatch                   Bump patch version (e.g. 14.2.1 -> 14.2.2) and publish release"
    Write-Host "  -BumpMinor                   Bump minor version (e.g. 14.2.1 -> 14.3.0) and publish release"
    Write-Host "  -Version <X.Y.Z>             Set explicit semver version and publish release"
    Write-Host "Optional flags: -SyncUpstream -SyncSecrets -PreRelease -ForceTag -NoWatch -DryRun -ReleaseNotes <text>"
    exit 1
}

if ($BumpPatch -and $BumpMinor) {
    throw "Choose only one of -BumpPatch or -BumpMinor."
}

$currentVersion = Get-MulicCurrentVersion -RepoRoot $repoRoot
$targetVersion = if ($hasVersionFlag) {
    Step-MulicVersion -CurrentVersion $currentVersion -BumpPatch:$BumpPatch -BumpMinor:$BumpMinor -TargetVersion $Version
} else {
    $currentVersion
}

Write-StageLog "=== Mulic Pipeline | Repo: $repoSlug | Current: v$currentVersion | Target: v$targetVersion | DryRun: $DryRun ===" "Cyan"

# ==============================================================================
# STAGE 1: PREFLIGHT & INTEGRITY
# ==============================================================================
Write-StageLog "`n[Stage 1/6] Preflight & integrity checks..." "Cyan"
$pf = Test-MulicPreFlight -RepoRoot $repoRoot
Write-StageLog "  Git branch: $($pf.Branch) | strings.xml keys: $($pf.StringKeys) | mulic_*.ps1 parsed: $($pf.ScriptFiles)" "Green"

& $gh auth status | Out-Null
if ($LASTEXITCODE -ne 0) {
    throw "gh CLI is not authenticated. Run 'gh auth login' first."
}
Write-StageLog "  gh CLI auth: OK" "Green"

if (-not $SyncSecrets) {
    $secrets = Test-MulicSigningSecretsPresent -RepoSlug $repoSlug
    Write-StageLog "  GitHub Actions signing secrets present: $($secrets -join ', ')" "Green"
} else {
    Write-StageLog "  Signing secrets will be refreshed in Stage 4 (-SyncSecrets)." "Yellow"
}

if ($CheckOnly) {
    Write-StageLog "`nCheckOnly complete. All preflight checks passed." "Green"
    exit 0
}

# ==============================================================================
# STAGE 2: OPTIONAL UPSTREAM SYNC
# ==============================================================================
if ($SyncUpstream) {
    Write-StageLog "`n[Stage 2/6] Syncing with upstream/main..." "Cyan"
    $syncScript = Join-Path $PSScriptRoot "mulic_upstream_sync.ps1"
    $syncArgs = @("-ExecutionPolicy", "Bypass", "-File", $syncScript)
    if ($DryRun) { $syncArgs += "-DryRun" }
    & powershell @syncArgs
    if ($LASTEXITCODE -ne 0) {
        throw "Upstream sync failed. Resolve conflicts before continuing the release pipeline."
    }
} else {
    Write-StageLog "`n[Stage 2/6] Upstream sync skipped (pass -SyncUpstream to enable)." "DarkGray"
}

# ==============================================================================
# STAGE 3: VERSION BUMP & STRUCTURED COMMITS
# ==============================================================================
Write-StageLog "`n[Stage 3/6] Version bump & structured commits..." "Cyan"
$autoNotes = Get-MulicChangelogSinceLastTag -RepoRoot $repoRoot
$effectiveNotes = if (-not [string]::IsNullOrWhiteSpace($ReleaseNotes)) { $ReleaseNotes.Trim() } else { $autoNotes }

if (-not $TestBuildOnly) {
    $cmp = Compare-MulicVersion -Left $targetVersion -Right $currentVersion
    if ($cmp -lt 0 -and -not $ForceTag) {
        throw "Target version v$targetVersion is older than current v$currentVersion. Pass -ForceTag to override."
    }
    if ($cmp -eq 0 -and -not $ForceTag) {
        $prevEAP = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        $null = & $git -C $repoRoot rev-parse -q --verify "refs/tags/v$targetVersion" 2>$null
        $tagExists = ($LASTEXITCODE -eq 0)
        $ErrorActionPreference = $prevEAP
        if ($tagExists) {
            throw "Tag v$targetVersion already exists. Bump version (-BumpPatch / -BumpMinor) or pass -ForceTag."
        }
    }

    if ($targetVersion -ne $currentVersion) {
        $changed = Update-MulicVersionFiles -RepoRoot $repoRoot -OldVersion $currentVersion -NewVersion $targetVersion -DryRun:$DryRun
        Write-StageLog "  Version files to update ($($changed.Count)): $($changed -join ', ')" "Yellow"
        if ($DryRun) {
            Write-StageLog "  [DryRun] Would commit A: chore(mulic): bump appVersion to $targetVersion (gradle.properties)" "DarkGray"
            Write-StageLog "  [DryRun] Would commit B: docs(mulic): update site and docs for v$targetVersion (docs/*, MULIC.md)" "DarkGray"
        } else {
            if ("gradle.properties" -in $changed) {
                & $git -C $repoRoot add gradle.properties
                & $git -C $repoRoot commit -m "chore(mulic): bump appVersion to $targetVersion"
                if ($LASTEXITCODE -ne 0) { throw "Failed committing gradle.properties version bump." }
                Write-StageLog "  Committed: chore(mulic): bump appVersion to $targetVersion" "Green"
            }
            $docFiles = @($changed | Where-Object { $_ -ne "gradle.properties" })
            if ($docFiles.Count -gt 0) {
                & $git -C $repoRoot add @docFiles
                & $git -C $repoRoot commit -m "docs(mulic): update site and docs for v$targetVersion"
                if ($LASTEXITCODE -ne 0) { throw "Failed committing docs version update." }
                Write-StageLog "  Committed: docs(mulic): update site and docs for v$targetVersion" "Green"
            }
        }
    } else {
        Write-StageLog "  Version unchanged (v$targetVersion); no version-bump commits needed." "DarkGray"
    }
} else {
    Write-StageLog "  TestBuildOnly mode; skipping version bump and tag." "DarkGray"
}

# ==============================================================================
# STAGE 4: OPTIONAL SIGNING SECRET SYNC
# ==============================================================================
if ($SyncSecrets) {
    Write-StageLog "`n[Stage 4/6] Syncing local signing secrets to $repoSlug..." "Cyan"
    if ($DryRun) {
        Write-StageLog "  [DryRun] Would upload KEYSTORE_PATH, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD silently." "DarkGray"
    } else {
        Push-MulicGitHubSecrets -RepoRoot $repoRoot -RepoSlug $repoSlug
        Write-StageLog "  Uploaded 4 encrypted signing secrets cleanly." "Green"
    }
} else {
    Write-StageLog "`n[Stage 4/6] Secret sync skipped (pass -SyncSecrets to refresh)." "DarkGray"
}

# ==============================================================================
# STAGE 5: PUSH & TRIGGER CI
# ==============================================================================
Write-StageLog "`n[Stage 5/6] Push & trigger CI..." "Cyan"
$tagName = "v$targetVersion"

if ($DryRun) {
    Write-StageLog "  [DryRun] Would push branch 'mulic' to origin." "DarkGray"
    if ($TestBuildOnly) {
        Write-StageLog "  [DryRun] Would dispatch $workflowFile with publish_release=false." "DarkGray"
    } else {
        Write-StageLog "  [DryRun] Would tag '$tagName' and push to origin." "DarkGray"
        Write-StageLog "  [DryRun] Changelog preview:`n$effectiveNotes" "DarkGray"
    }
    Write-StageLog "`nDryRun finished. No files modified and nothing pushed." "Green"
    exit 0
}

Push-MulicRefs -RepoRoot $repoRoot -Refs @("mulic") -RepoSlug $repoSlug
Write-StageLog "  Pushed 'mulic' to $repoSlug." "Green"

if ($TestBuildOnly) {
    & $gh workflow run $workflowFile --repo $repoSlug --ref mulic -f publish_release=false
    if ($LASTEXITCODE -ne 0) { throw "Failed dispatching test CI build." }
    Write-StageLog "  Dispatched test CI build ($workflowFile, publish_release=false)." "Green"
} else {
    $tagArgs = @("-C", $repoRoot, "tag", "-a", $tagName, "-m", "Mulic $tagName")
    if ($ForceTag) {
        $tagArgs = @("-C", $repoRoot, "tag", "-f", "-a", $tagName, "-m", "Mulic $tagName")
    }
    & $git @tagArgs
    if ($LASTEXITCODE -ne 0) { throw "Failed creating tag $tagName." }
    Push-MulicRefs -RepoRoot $repoRoot -Refs @($tagName) -Force:$ForceTag -RepoSlug $repoSlug
    Write-StageLog "  Tagged and pushed '$tagName' to trigger signed release CI." "Green"
}

# ==============================================================================
# STAGE 6: WATCH CI, VERIFY RELEASE & PAGES
# ==============================================================================
Write-StageLog "`n[Stage 6/6] Locating CI run..." "Cyan"
Start-Sleep -Seconds 5
$expectedBranch = if ($TestBuildOnly) { "mulic" } else { $tagName }
$runs = & $gh run list --repo $repoSlug --workflow $workflowFile --limit 5 --json databaseId,status,conclusion,headBranch,url | ConvertFrom-Json
$targetRun = $runs | Where-Object { $_.headBranch -eq $expectedBranch } | Select-Object -First 1
if ($null -eq $targetRun) {
    $targetRun = $runs | Select-Object -First 1
}
if ($null -eq $targetRun) {
    throw "Could not find a recently triggered $workflowFile run."
}
Write-StageLog "  CI Run #$($targetRun.databaseId): $($targetRun.url)" "Cyan"

if ($NoWatch) {
    Write-StageLog "  -NoWatch set; exiting while CI runs in the background." "Yellow"
    exit 0
}

Write-StageLog "  Watching CI run until completion..." "Cyan"
& $gh run watch $targetRun.databaseId --repo $repoSlug --exit-status
if ($LASTEXITCODE -ne 0) {
    throw "CI run $($targetRun.databaseId) failed. Inspect: $($targetRun.url)"
}
Write-StageLog "  CI run PASSED!" "Green"

if (-not $TestBuildOnly) {
    $release = & $gh release view $tagName --repo $repoSlug --json url,name,assets,body | ConvertFrom-Json
    if (-not [string]::IsNullOrWhiteSpace($ReleaseNotes)) {
        $notesFile = Join-Path $buildDir "mulic_release_notes.md"
        $shaLine = ($release.assets | Where-Object { $_.name -eq "SHA256SUMS.txt" } | Select-Object -First 1)
        $shaDigest = ($release.assets | Where-Object { $_.name -eq "Mulic.apk" } | Select-Object -First 1).digest
        $customBody = @"
## Mulic $tagName

$($ReleaseNotes.Trim())

### Downloads & Verification

| File | SHA-256 |
| :--- | :--- |
| ``Mulic.apk`` | ``$($shaDigest -replace '^sha256:', '')`` |
"@
        Write-MulicUtf8NoBom -Path $notesFile -Content $customBody
        $channelFlag = if ($PreRelease) { "--prerelease" } else { "--latest" }
        & $gh release edit $tagName --repo $repoSlug --notes-file $notesFile $channelFlag | Out-Null
    }
    Write-StageLog "  Release verified: $($release.url)" "Green"
    foreach ($asset in $release.assets) {
        Write-StageLog "    Asset: $($asset.name) ($($asset.size) bytes)" "Green"
    }
}

$pages = & $gh api "repos/$repoSlug/pages" | ConvertFrom-Json
Write-StageLog "  GitHub Pages: $($pages.html_url) (status: $($pages.status))" "Green"
Write-StageLog "`nPipeline complete! Log saved to $logPath" "Green"
exit 0
