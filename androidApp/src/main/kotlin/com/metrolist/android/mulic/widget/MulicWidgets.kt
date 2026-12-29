package com.metrolist.android.mulic.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.metrolist.android.R
import com.metrolist.android.widget.MusicWidgetReceiver
import com.metrolist.android.widget.WidgetColorSchemes
import com.metrolist.android.widget.WidgetControls
import com.metrolist.android.widget.WidgetState
import com.metrolist.android.widget.appWidgetSizes
import com.metrolist.android.widget.hasExactAppWidgetSizes
import com.metrolist.android.widget.resolveWidgetColorSchemes
import com.metrolist.android.widget.sizedRemoteViews
import com.metrolist.android.widget.widgetActionPendingIntent
import timber.log.Timber
import kotlin.math.roundToInt

internal const val MULIC_WIDGET_ARTWORK_PX = 544

private const val ENABLED_ALPHA = 255
private const val DISABLED_ALPHA = 97

/** What a Mulic widget draws: the playback state plus the song's square-cropped-on-demand artwork, null when there is none. */
internal class MulicWidgetFrame(
    val state: WidgetState,
    val controls: WidgetControls,
    val artwork: Bitmap?,
    val schemes: WidgetColorSchemes,
)

/** Every Mulic widget. Adding one here is enough for playback, theme and restore updates to reach it. */
internal enum class MulicWidget(
    val receiver: Class<out MulicWidgetReceiver>,
    val render: (Context, Int, Int, MulicWidgetFrame) -> RemoteViews,
) {
    MINI(MulicMiniWidgetReceiver::class.java, ::renderMiniWidget),
    COVER(MulicCoverWidgetReceiver::class.java, ::renderCoverWidget),
    DOT_MATRIX(MulicDotWidgetReceiver::class.java, ::renderDotWidget),
    ;

    fun ids(
        context: Context,
        manager: AppWidgetManager,
    ): IntArray = manager.getAppWidgetIds(ComponentName(context, receiver))
}

internal class MulicWidgetRenderer(
    private val context: Context,
    private val loadArtwork: suspend (String) -> Bitmap?,
    private val resolveSchemes: (Bitmap?) -> WidgetColorSchemes = { resolveWidgetColorSchemes(context, null) },
) {
    private var cachedArtwork: Pair<String, Bitmap>? = null

    fun hasInstalled(manager: AppWidgetManager): Boolean = MulicWidget.entries.any { it.ids(context, manager).isNotEmpty() }

    suspend fun update(
        manager: AppWidgetManager,
        state: WidgetState,
        controls: WidgetControls,
    ) {
        val installed = MulicWidget.entries.map { it to it.ids(context, manager) }.filter { (_, ids) -> ids.isNotEmpty() }
        if (installed.isEmpty()) return
        val art = artwork(state.artworkUri)
        val frame = MulicWidgetFrame(state, controls, art, resolveSchemes(art))
        installed.forEach { (widget, ids) ->
            ids.forEach { id ->
                try {
                    val options = manager.getAppWidgetOptions(id)
                    val sizes = appWidgetSizes(options)
                    val views = sizes.map { (width, height) -> widget.render(context, width, height, frame) }
                    manager.updateAppWidget(id, sizedRemoteViews(sizes, views, hasExactAppWidgetSizes(options)))
                } catch (error: RuntimeException) {
                    Timber.w(error, "Failed to update %s widget %d", widget, id)
                }
            }
        }
    }

    private suspend fun artwork(uri: String?): Bitmap? {
        if (uri == null) return null
        cachedArtwork?.let { (cachedUri, bitmap) -> if (cachedUri == uri) return bitmap }
        return loadArtwork(uri).also { cachedArtwork = it?.let { bitmap -> uri to bitmap } }
    }
}

internal fun Context.dpToPx(dp: Float): Int = (dp * resources.displayMetrics.density).roundToInt()

/** Centers a [cardWidth] by [cardHeight] dp card inside a launcher cell that may be larger. */
internal fun RemoteViews.centerCard(
    context: Context,
    width: Int,
    height: Int,
    cardWidth: Float,
    cardHeight: Float,
) {
    val horizontal = context.dpToPx((width - cardWidth).coerceAtLeast(0f) / 2f)
    val vertical = context.dpToPx((height - cardHeight).coerceAtLeast(0f) / 2f)
    setViewPadding(android.R.id.background, horizontal, vertical, horizontal, vertical)
}

internal fun RemoteViews.bindPlayPause(
    context: Context,
    button: Int,
    icon: Int?,
    controls: WidgetControls,
) {
    val playing = controls.playbackRequested
    icon?.let { setImageViewResource(it, if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play) }
    bindAction(
        context,
        button,
        icon,
        if (playing) R.string.pause else R.string.play,
        controls.canPlayPause,
        MusicWidgetReceiver.ACTION_PLAY_PAUSE,
        31,
    )
}

internal fun RemoteViews.bindPrevious(
    context: Context,
    button: Int,
    icon: Int,
    controls: WidgetControls,
) = bindAction(context, button, icon, R.string.previous, controls.canPrevious, MusicWidgetReceiver.ACTION_PREVIOUS, 30)

internal fun RemoteViews.bindNext(
    context: Context,
    button: Int,
    icon: Int,
    controls: WidgetControls,
) = bindAction(context, button, icon, R.string.next, controls.canNext, MusicWidgetReceiver.ACTION_NEXT, 32)

internal fun RemoteViews.bindShuffle(
    context: Context,
    button: Int,
    icon: Int,
    controls: WidgetControls,
    tintColors: Boolean = true,
) {
    if (tintColors) {
        val active = controls.isShuffleEnabled
        setInt(icon, "setColorFilter", context.getColor(if (active) R.color.mulic_widget_accent else R.color.mulic_widget_text_muted))
    }
    bindAction(context, button, icon, R.string.shuffle, controls.canShuffle, MusicWidgetReceiver.ACTION_SHUFFLE, 33)
}

internal fun RemoteViews.bindLike(
    context: Context,
    button: Int,
    icon: Int,
    controls: WidgetControls,
    isLiked: Boolean,
    tintColors: Boolean = true,
) {
    setImageViewResource(icon, if (isLiked) R.drawable.ic_widget_heart_nav else R.drawable.ic_widget_heart_outline_nav)
    if (tintColors) {
        setInt(icon, "setColorFilter", context.getColor(if (isLiked) R.color.mulic_widget_accent else R.color.mulic_widget_text_muted))
    }
    bindAction(
        context,
        button,
        icon,
        if (isLiked) R.string.unlike else R.string.action_like,
        controls.canLike,
        MusicWidgetReceiver.ACTION_LIKE,
        34,
    )
}

private fun RemoteViews.bindAction(
    context: Context,
    button: Int,
    icon: Int?,
    label: Int,
    enabled: Boolean,
    action: String,
    requestCode: Int,
) {
    setContentDescription(button, context.getString(label))
    setBoolean(button, "setEnabled", enabled)
    icon?.let { setInt(it, "setImageAlpha", if (enabled) ENABLED_ALPHA else DISABLED_ALPHA) }
    setOnClickPendingIntent(button, widgetActionPendingIntent(context, action, requestCode))
}
