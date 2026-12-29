package com.metrolist.android.mulic.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.metrolist.android.R
import com.metrolist.android.widget.openAppPendingIntent
import java.util.Locale

private const val CARD_MAX_HEIGHT_DP = 176f
private const val CARD_PADDING_DP = 16f
private const val ARTWORK_GAP_DP = 16f
private const val ARTWORK_MIN_WIDTH_DP = 260
private const val ARTWORK_DOTS = 28
private const val TWO_LINES_MIN_HEIGHT_DP = 140f
private const val TITLE_PITCH_DP = 2.3f

/** Monochrome dot-matrix player: halftone cover, dotted title and a single red accent. */
internal fun renderDotWidget(
    context: Context,
    width: Int,
    height: Int,
    frame: MulicWidgetFrame,
): RemoteViews =
    RemoteViews(context.packageName, R.layout.mulic_dot_widget).apply {
        val cardHeight = minOf(height.toFloat(), CARD_MAX_HEIGHT_DP)
        centerCard(context, width, height, width.toFloat(), cardHeight)

        val artworkSide = (cardHeight - 2 * CARD_PADDING_DP).coerceAtLeast(1f)
        val showArtwork = width >= ARTWORK_MIN_WIDTH_DP
        setViewVisibility(R.id.mulic_dot_artwork, if (showArtwork) View.VISIBLE else View.GONE)
        if (showArtwork) {
            val halftone = halftoneArtwork(frame.artworkOrLogo(context), context.dpToPx(artworkSide), ARTWORK_DOTS)
            setImageViewBitmap(R.id.mulic_dot_artwork, halftone)
        }

        val textWidth = width - 2 * CARD_PADDING_DP - if (showArtwork) artworkSide + ARTWORK_GAP_DP else 0f
        // Scripts the dot font lacks, such as Arabic or Japanese, use the plain text view instead.
        val dotTitle = dotMatrixText(frame.state.title)
        setViewVisibility(R.id.mulic_dot_title, if (dotTitle != null) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.mulic_dot_title_text, if (dotTitle == null) View.VISIBLE else View.GONE)
        setTextViewText(R.id.mulic_dot_title_text, frame.state.title)
        if (dotTitle != null) {
            val density = context.resources.displayMetrics.density
            val lines = if (cardHeight >= TWO_LINES_MIN_HEIGHT_DP) 2 else 1
            val color = context.getColor(R.color.mulic_dot_text)
            val title = dotMatrixBitmap(dotTitle, context.dpToPx(textWidth), TITLE_PITCH_DP * density, lines, color)
            setImageViewBitmap(R.id.mulic_dot_title, title)
            setContentDescription(R.id.mulic_dot_title, frame.state.title)
        }
        setTextViewText(R.id.mulic_dot_artist, frame.state.artist.uppercase(Locale.getDefault()))

        bindPrevious(context, R.id.mulic_dot_previous, R.id.mulic_dot_previous_icon, frame.controls)
        bindPlayPause(context, R.id.mulic_dot_play, R.id.mulic_dot_play_icon, frame.controls)
        bindNext(context, R.id.mulic_dot_next, R.id.mulic_dot_next_icon, frame.controls)
        setOnClickPendingIntent(android.R.id.background, openAppPendingIntent(context, 0))
    }
