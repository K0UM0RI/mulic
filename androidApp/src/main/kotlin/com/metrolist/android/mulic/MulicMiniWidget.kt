package com.metrolist.android.mulic

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.metrolist.android.R
import com.metrolist.android.widget.MusicWidgetReceiver
import com.metrolist.android.widget.WidgetColorSchemes
import com.metrolist.android.widget.WidgetControls
import com.metrolist.android.widget.WidgetState
import com.metrolist.android.widget.appWidgetSizes
import com.metrolist.android.widget.hasExactAppWidgetSizes
import com.metrolist.android.widget.openAppPendingIntent
import com.metrolist.android.widget.setWidgetTextColor
import com.metrolist.android.widget.setWidgetTint
import com.metrolist.android.widget.sizedRemoteViews
import com.metrolist.android.widget.widgetActionPendingIntent
import kotlin.math.roundToInt

// Same capsule height as ExpressiveMiniPlayerHeight, growing with the text the way the in-app player does.
private const val CAPSULE_HEIGHT_DP = 64f
private const val TEXT_HEIGHT_DP = 36f
private const val TEXT_VERTICAL_SPACE_DP = 20f

// Artwork, gaps and one button take 122dp and each further button 44dp, so these keep about 60dp or more for the title.
private const val TEXT_MIN_WIDTH_DP = 180
private const val NEXT_MIN_WIDTH_DP = 230
private const val PREVIOUS_MIN_WIDTH_DP = 290

private const val ENABLED_ALPHA = 255
private const val DISABLED_ALPHA = 97

/** Home screen version of the app's expressive mini player: artwork, title, artist and transport buttons in one capsule. */
internal fun createMulicMiniWidget(
    context: Context,
    options: Bundle,
    state: WidgetState,
    artwork: Bitmap,
    controls: WidgetControls,
    schemes: WidgetColorSchemes,
): RemoteViews {
    val sizes = appWidgetSizes(options)
    val views =
        sizes.map { (width, height) ->
            RemoteViews(context.packageName, R.layout.mulic_mini_widget).apply {
                setImageViewBitmap(R.id.mulic_mini_artwork, artwork)
                setTextViewText(R.id.mulic_mini_title, state.title)
                setTextViewText(R.id.mulic_mini_artist, state.artist)
                fitTo(context, width, height)
                bindControls(context, controls)
                bindColors(context, schemes)
                setOnClickPendingIntent(android.R.id.background, openAppPendingIntent(context, 0))
            }
        }
    return sizedRemoteViews(sizes, views, hasExactAppWidgetSizes(options))
}

private fun RemoteViews.fitTo(
    context: Context,
    width: Int,
    height: Int,
) {
    fun show(
        id: Int,
        visible: Boolean,
        hidden: Int = View.GONE,
    ) = setViewVisibility(id, if (visible) View.VISIBLE else hidden)

    // INVISIBLE keeps the text column's weight, so the artwork and the button stay at opposite ends.
    show(R.id.mulic_mini_text, width >= TEXT_MIN_WIDTH_DP, hidden = View.INVISIBLE)
    show(R.id.mulic_mini_next, width >= NEXT_MIN_WIDTH_DP)
    show(R.id.mulic_mini_previous, width >= PREVIOUS_MIN_WIDTH_DP)

    val textHeight = TEXT_HEIGHT_DP * context.resources.configuration.fontScale
    show(R.id.mulic_mini_artist, height >= textHeight)

    val capsuleHeight = maxOf(CAPSULE_HEIGHT_DP, textHeight + TEXT_VERTICAL_SPACE_DP)
    val inset = ((height - capsuleHeight).coerceAtLeast(0f) / 2f * context.resources.displayMetrics.density).roundToInt()
    setViewPadding(android.R.id.background, 0, inset, 0, inset)
}

private fun RemoteViews.bindControls(
    context: Context,
    controls: WidgetControls,
) {
    fun bind(
        button: Int,
        icon: Int,
        label: Int,
        enabled: Boolean,
        action: String,
        requestCode: Int,
    ) {
        setContentDescription(button, context.getString(label))
        setBoolean(button, "setEnabled", enabled)
        setInt(icon, "setImageAlpha", if (enabled) ENABLED_ALPHA else DISABLED_ALPHA)
        setOnClickPendingIntent(button, widgetActionPendingIntent(context, action, requestCode))
    }

    val playing = controls.playbackRequested
    setImageViewResource(R.id.mulic_mini_play_icon, if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
    bind(
        R.id.mulic_mini_previous,
        R.id.mulic_mini_previous_icon,
        R.string.previous,
        controls.canPrevious,
        MusicWidgetReceiver.ACTION_PREVIOUS,
        30,
    )
    bind(
        R.id.mulic_mini_play,
        R.id.mulic_mini_play_icon,
        if (playing) R.string.pause else R.string.play,
        controls.canPlayPause,
        MusicWidgetReceiver.ACTION_PLAY_PAUSE,
        31,
    )
    bind(
        R.id.mulic_mini_next,
        R.id.mulic_mini_next_icon,
        R.string.next,
        controls.canNext,
        MusicWidgetReceiver.ACTION_NEXT,
        32,
    )
}

/** Uses the same color roles as ExpressiveMiniPlayer. */
private fun RemoteViews.bindColors(
    context: Context,
    schemes: WidgetColorSchemes,
) {
    setWidgetTint(context, R.id.mulic_mini_capsule, schemes) { it.primaryContainer }
    setWidgetTextColor(context, R.id.mulic_mini_title, schemes) { it.onPrimaryContainer }
    setWidgetTextColor(context, R.id.mulic_mini_artist, schemes) { it.onPrimaryContainer.copy(alpha = 0.7f) }
    setWidgetTint(context, R.id.mulic_mini_previous_background, schemes) { it.onPrimary }
    setWidgetTint(context, R.id.mulic_mini_previous_icon, schemes) { it.primary }
    setWidgetTint(context, R.id.mulic_mini_play_background, schemes) { it.primary }
    setWidgetTint(context, R.id.mulic_mini_play_icon, schemes) { it.onPrimary }
    setWidgetTint(context, R.id.mulic_mini_next_background, schemes) { it.onPrimary }
    setWidgetTint(context, R.id.mulic_mini_next_icon, schemes) { it.primary }
}
