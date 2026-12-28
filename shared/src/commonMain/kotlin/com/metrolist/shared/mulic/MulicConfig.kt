package com.metrolist.shared.mulic

/**
 * Central identity and release configuration for the Mulic fork.
 * Keeping these constants isolated minimizes merge conflicts with upstream Metrolist.
 */
object MulicConfig {
    const val APP_NAME = "Mulic"
    const val APPLICATION_ID = "com.koumori.mulic"
    const val GITHUB_OWNER = "K0UM0RI"
    const val GITHUB_REPO = "mulic"
    const val MAINTAINER_NAME = "K0UM0RI"
    const val MAINTAINER_GITHUB_URL = "https://github.com/$GITHUB_OWNER"

    const val REPO_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO"
    const val ISSUES_URL = "$REPO_URL/issues"
    const val LICENSE_URL = "$REPO_URL/blob/mulic/LICENSE"
    const val WEBSITE_URL = "https://k0um0ri.github.io/mulic/"
    const val PRIVACY_POLICY_URL = "https://k0um0ri.github.io/mulic/privacy.html"
    const val TERMS_URL = "https://k0um0ri.github.io/mulic/terms.html"
    const val UPSTREAM_REPO_URL = "https://github.com/MetrolistGroup/Metrolist"

    const val RELEASES_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=50"
    const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val NIGHTLY_RELEASE_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/tags/nightly"

    const val APK_NAME = "Mulic.apk"
    const val BACKUP_FILENAME_PREFIX = "mulic-backup"
    const val UPDATE_CACHE_SOURCE = "github-releases-mulic-v1"
}

/**
 * Compile-time feature flags for Mulic's staged modifications.
 * Upstream screens and services check these flags instead of deleting upstream files,
 * keeping future `git merge upstream/main` operations clean.
 */
object MulicFeatures {
    /** Phase 2: Spotify-inspired navigation and library/home layout using Metrolist's M3 theme. */
    const val SPOTIFY_LAYOUT = true

    /** Phase 2: Hide unused bloat (Listen Together, Discord RPC, Last.fm, Shazam, Explore, etc.). */
    const val HIDE_BLOAT_FEATURES = true

    /** Phase 3: Full-playlist persisted Fisher-Yates shuffle with strict offline filtering. */
    const val TRUE_OFFLINE_SHUFFLE = true

    /** Phase 4: Queue offline listens in Room and replay YouTube watch-history pings when online. */
    const val OFFLINE_YOUTUBE_HISTORY_SYNC = true

    /** Phase 5: Sync custom listening stats to Google Drive's hidden appDataFolder. */
    const val DRIVE_APPDATA_STATS_SYNC = true

    /** Keep UI locked to English while preserving upstream locale folders on disk for conflict-free merges. */
    const val ENGLISH_ONLY_UI = true

    /** Hide non-essential settings pages/options and lock requested defaults while preserving upstream code. */
    const val MINIMAL_SETTINGS = false

    val DEFAULT_HIDDEN_HOME_SECTIONS: Set<String> = setOf("trending", "album_charts")

    fun isHomeSectionHiddenByDefault(sectionKey: String): Boolean = HIDE_BLOAT_FEATURES && sectionKey in DEFAULT_HIDDEN_HOME_SECTIONS

    val SLEEP_TIMER_PRESET_MINUTES: List<Int> = listOf(5, 15, 30, 45, 60)
}
