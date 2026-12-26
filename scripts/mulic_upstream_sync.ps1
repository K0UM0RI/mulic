<#
.SYNOPSIS
    Syncs Mulic's `mulic` branch with `upstream/main` cleanly.
.DESCRIPTION
    Fetches `upstream`, checks incoming commits, merges `upstream/<UpstreamBranch>` without
    auto-resolving conflicts, and runs Mulic preflight checks after a clean merge.
.PARAMETER DryRun
    Fetch and show incoming commits and diffstat without merging.
.PARAMETER NoPreflight
    Skip post-merge preflight verification checks.
.PARAMETER UpstreamBranch
    Upstream branch to merge (defaults to `main`).
#>

param(
    [switch]$DryRun,
    [switch]$NoPreflight,
    [string]$UpstreamBranch = "main"
)

$ErrorActionPreference = "Stop"

. (Join-Path $PSScriptRoot "mulic_common.ps1")

$repoRoot = Get-MulicRepoRoot -ScriptsDir $PSScriptRoot
$git = Resolve-MulicGitExe

$branch = (& $git -C $repoRoot branch --show-current).Trim()
if ($branch -ne "mulic") {
    throw "Expected branch 'mulic', but currently on '$branch'."
}

$dirty = @(& $git -C $repoRoot status --short)
if ($dirty.Count -gt 0) {
    throw "Working tree is not clean. Commit or stash changes before syncing upstream:`n$($dirty -join "`n")"
}

Write-Host "=== Fetching upstream/$UpstreamBranch ===" -ForegroundColor Cyan
& $git -C $repoRoot fetch upstream $UpstreamBranch
if ($LASTEXITCODE -ne 0) {
    throw "git fetch upstream $UpstreamBranch failed."
}

$incoming = @(& $git -C $repoRoot log --oneline "HEAD..upstream/$UpstreamBranch")
if ($incoming.Count -eq 0) {
    Write-Host "Already up to date with upstream/$UpstreamBranch." -ForegroundColor Green
    exit 0
}

Write-Host ("Incoming commits from upstream/${UpstreamBranch}: " + $incoming.Count) -ForegroundColor Yellow
$incoming | ForEach-Object { Write-Host "  $_" }

if ($DryRun) {
    Write-Host "`n=== Diffstat (DryRun) ===" -ForegroundColor Cyan
    & $git -C $repoRoot diff --stat "HEAD..upstream/$UpstreamBranch"
    Write-Host "`nDryRun complete; no merge performed." -ForegroundColor Green
    exit 0
}

Write-Host "`n=== Merging upstream/$UpstreamBranch into mulic ===" -ForegroundColor Cyan
& $git -C $repoRoot merge --no-edit "upstream/$UpstreamBranch"
if ($LASTEXITCODE -ne 0) {
    $conflicts = @(& $git -C $repoRoot diff --name-only --diff-filter=U)
    Write-Host "`nMerge stopped with conflicts in $($conflicts.Count) file(s):" -ForegroundColor Red
    $conflicts | ForEach-Object { Write-Host "  $_" -ForegroundColor Red }
    Write-Host "`nResolve conflicts following MULIC.md (or .mulic-local\UPSTREAM_SYNC.md), then run:" -ForegroundColor Yellow
    Write-Host "  git add <resolved-files> ; git commit" -ForegroundColor Yellow
    Write-Host "Or abort with: git merge --abort" -ForegroundColor Yellow
    exit 1
}

if (-not $NoPreflight) {
    Write-Host "`n=== Running post-merge preflight checks ===" -ForegroundColor Cyan
    $pf = Test-MulicPreFlight -RepoRoot $repoRoot
    Write-Host "Preflight passed (branch=$($pf.Branch), strings=$($pf.StringKeys), scripts=$($pf.ScriptFiles))." -ForegroundColor Green
}

Write-Host "`nUpstream merge complete. Ready to push or run scripts\mulic_pipeline.ps1." -ForegroundColor Green
exit 0
