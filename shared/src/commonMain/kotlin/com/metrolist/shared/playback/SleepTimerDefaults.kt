package com.metrolist.shared.playback

import com.metrolist.shared.mulic.MulicFeatures

data class SleepTimerDefaults(
    val durationMinutes: Int = 15,
    val finishCurrentSong: Boolean = false,
    val fadeOut: Boolean = MulicFeatures.SPOTIFY_LAYOUT,
)
