package com.metrolist.android.utils

import com.metrolist.android.BuildConfig
import com.metrolist.shared.utils.isCrashReportingAvailable

/** The FOSS flavor and Mulic builds without crash reporting never offer Sentry settings. */
internal fun isAndroidCrashReportingAvailable(): Boolean =
    BuildConfig.CRASH_REPORTING_ENABLED && BuildConfig.FLAVOR != "foss" && isCrashReportingAvailable()
