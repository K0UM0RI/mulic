package com.metrolist.android.mulic.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.metrolist.android.R
import com.metrolist.android.widget.openAppPendingIntent

private const val CARD_HEIGHT_DP = 76f
private const val CARD_RADIUS_DP = 20f
private const val ARTWORK_ASPECT = 1.25f
private const val NARROW_ARTWORK_ASPECT = 1f

// The text starts just inside the faded end of the artwork.
private const val TEXT_START_FRACTION = 0.93f

// One launcher cell shows only the cover with play/pause. Wider cards add next, then the text, then previous.
private const val ROW_MIN_WIDTH_DP = 110
private const val NEXT_MIN_WIDTH_DP = 150
private const val TEXT_MIN_WIDTH_DP = 200
private const val TEXT_AND_NEXT_MIN_WIDTH_DP = 240
private const val PREVIOUS_MIN_WIDTH_DP = 290

private const val TEXT_HEIGHT_DP = 36f

/** One-row player in Mulic's own dark and green theme, usable from one cell up to the full row. */
internal fun renderMiniWidget(
    context: Context,
    width: Int,
    height: Int,
    frame: MulicWidgetFrame,
): RemoteViews =
    RemoteViews(context.packageName, R.layout.mulic_mini_widget).apply {
        val tile = width < ROW_MIN_WIDTH_DP
        val cardHeight = minOf(height.toFloat(), CARD_HEIGHT_DP, if (tile) width.toFloat() else CARD_HEIGHT_DP).coerceAtLeast(1f)
        centerCard(context, width, height, if (tile) cardHeight else width.toFloat(), cardHeight)

        val heightPx = context.dpToPx(cardHeight).coerceAtLeast(1)
        val radius = context.dpToPx(CARD_RADIUS_DP).toFloat()
        val source = frame.artworkOrLogo(context)
        val artworkWidth = cardHeight * if (width >= PREVIOUS_MIN_WIDTH_DP) ARTWORK_ASPECT else NARROW_ARTWORK_ASPECT
        setImageViewBitmap(
            R.id.mulic_mini_artwork,
            if (tile) {
                roundedArtwork(source, heightPx, radius)
            } else {
                fadingArtwork(source, context.dpToPx(artworkWidth).coerceAtLeast(1), heightPx, radius)
            },
        )

        val showText = width >= TEXT_MIN_WIDTH_DP
        // INVISIBLE keeps the column's weight so the buttons stay at the end; a tile centers its one button instead.
        setViewVisibility(
            R.id.mulic_mini_text,
            when {
                showText -> View.VISIBLE
                tile -> View.GONE
                else -> View.INVISIBLE
            },
        )
        val showNext = width >= TEXT_AND_NEXT_MIN_WIDTH_DP || width in NEXT_MIN_WIDTH_DP until TEXT_MIN_WIDTH_DP
        setViewVisibility(R.id.mulic_mini_next, if (showNext) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.mulic_mini_previous, if (width >= PREVIOUS_MIN_WIDTH_DP) View.VISIBLE else View.GONE)
        val textHeight = TEXT_HEIGHT_DP * context.resources.configuration.fontScale
        setViewVisibility(R.id.mulic_mini_artist, if (cardHeight >= textHeight) View.VISIBLE else View.GONE)
        val rowStart = if (showText) context.dpToPx(artworkWidth * TEXT_START_FRACTION) else 0
        setViewPadding(R.id.mulic_mini_row, rowStart, 0, if (tile) 0 else context.dpToPx(10f), 0)

        setTextViewText(R.id.mulic_mini_title, frame.state.title)
        setTextViewText(R.id.mulic_mini_artist, frame.state.artist)
        setViewVisibility(R.id.mulic_mini_glow, if (frame.controls.playbackRequested && !tile) View.VISIBLE else View.GONE)

        bindPrevious(context, R.id.mulic_mini_previous, R.id.mulic_mini_previous_icon, frame.controls)
        bindPlayPause(context, R.id.mulic_mini_play, R.id.mulic_mini_play_icon, frame.controls)
        bindNext(context, R.id.mulic_mini_next, R.id.mulic_mini_next_icon, frame.controls)
        if (tile) {
            bindPlayPause(context, android.R.id.background, null, frame.controls)
        } else {
            setOnClickPendingIntent(android.R.id.background, openAppPendingIntent(context, 0))
        }
    }
