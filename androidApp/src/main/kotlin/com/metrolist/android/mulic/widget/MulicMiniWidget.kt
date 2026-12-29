package com.metrolist.android.mulic.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.metrolist.android.R
import com.metrolist.android.widget.openAppPendingIntent

private const val CARD_HEIGHT_DP = 82f
private const val CARD_RADIUS_DP = 22f
private const val ARTWORK_RADIUS_DP = 15f
private const val CONTENT_PADDING_DP = 8f

// Responsive breakpoints matching 1x1, 2x1, 3x1 and 4x1 launcher grids.
private const val ROW_MIN_WIDTH_DP = 120
private const val TITLE_MIN_WIDTH_DP = 210
private const val FULL_MIN_WIDTH_DP = 290

/** One-row player in Mulic's dark and green theme with stacked title and up to 5 large controls. */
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

        val contentPaddingPx = if (tile) 0 else context.dpToPx(CONTENT_PADDING_DP)
        setViewPadding(R.id.mulic_mini_content, contentPaddingPx, contentPaddingPx, contentPaddingPx, contentPaddingPx)

        val artDp = if (tile) cardHeight else (cardHeight - 2 * CONTENT_PADDING_DP).coerceAtLeast(1f)
        val artPx = context.dpToPx(artDp).coerceIn(1, MULIC_WIDGET_ARTWORK_PX)
        val radiusDp = if (tile) CARD_RADIUS_DP else ARTWORK_RADIUS_DP
        val radiusPx = (radiusDp / artDp * artPx).coerceAtLeast(0f)
        setImageViewBitmap(R.id.mulic_mini_artwork, roundedArtwork(frame.artworkOrLogo(context), artPx, radiusPx))

        setViewVisibility(R.id.mulic_mini_right, if (tile) View.GONE else View.VISIBLE)
        setViewVisibility(R.id.mulic_mini_glow, if (frame.controls.playbackRequested && !tile) View.VISIBLE else View.GONE)

        val showTitle = width >= TITLE_MIN_WIDTH_DP
        val showFull = width >= FULL_MIN_WIDTH_DP
        setViewVisibility(R.id.mulic_mini_title, if (showTitle) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.mulic_mini_shuffle, if (showFull) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.mulic_mini_previous, if (showTitle) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.mulic_mini_like, if (showTitle) View.VISIBLE else View.GONE)

        val header =
            if (showFull && frame.state.artist.isNotBlank()) {
                "${frame.state.title} · ${frame.state.artist}"
            } else {
                frame.state.title
            }
        setTextViewText(R.id.mulic_mini_title, header)

        bindShuffle(context, R.id.mulic_mini_shuffle, R.id.mulic_mini_shuffle_icon, frame.controls)
        bindPrevious(context, R.id.mulic_mini_previous, R.id.mulic_mini_previous_icon, frame.controls)
        bindPlayPause(context, R.id.mulic_mini_play, R.id.mulic_mini_play_icon, frame.controls)
        bindNext(context, R.id.mulic_mini_next, R.id.mulic_mini_next_icon, frame.controls)
        bindLike(context, R.id.mulic_mini_like, R.id.mulic_mini_like_icon, frame.controls, frame.state.isLiked)
        if (tile) {
            bindPlayPause(context, android.R.id.background, null, frame.controls)
        } else {
            setOnClickPendingIntent(android.R.id.background, openAppPendingIntent(context, 0))
        }
    }
