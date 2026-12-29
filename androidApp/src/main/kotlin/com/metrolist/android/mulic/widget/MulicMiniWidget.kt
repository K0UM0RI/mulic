package com.metrolist.android.mulic.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.metrolist.android.R
import com.metrolist.android.widget.cookie12MaskBitmap
import com.metrolist.android.widget.getCookie9Bitmap
import com.metrolist.android.widget.openAppPendingIntent
import com.metrolist.android.widget.setWidgetTextColor
import com.metrolist.android.widget.setWidgetTint
import com.metrolist.android.widget.widgetSurfaceRole
import android.R as AndroidR

private const val CARD_HEIGHT_DP = 74f
private const val CARD_RADIUS_DP = 20f
private const val CONTENT_PADDING_DP = 6f
private const val COMPACT_CONTENT_PADDING_DP = 4f
private const val COMPACT_HEIGHT_DP = 64

// Responsive breakpoints matching 1x1, 2x1, 3x1 and 4x1 launcher grids.
private const val ROW_MIN_WIDTH_DP = 156
private const val TITLE_MIN_WIDTH_DP = 210
private const val FULL_MIN_WIDTH_DP = 290

/** Resizable one-row player matching Metrolist's skinny 74dp Material You pill with up to 5 controls. */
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

        setViewVisibility(R.id.mulic_mini_tile_artwork, if (tile) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.mulic_mini_pill_container, if (tile) View.GONE else View.VISIBLE)

        val source = frame.artworkOrLogo(context)
        if (tile) {
            val artPx = context.dpToPx(cardHeight).coerceIn(1, MULIC_WIDGET_ARTWORK_PX)
            val radiusPx = (CARD_RADIUS_DP / cardHeight * artPx).coerceAtLeast(0f)
            setImageViewBitmap(R.id.mulic_mini_tile_artwork, roundedArtwork(source, artPx, radiusPx))
            bindPlayPause(context, AndroidR.id.background, null, frame.controls)
            return@apply
        }

        val fontScale = context.resources.configuration.fontScale.coerceAtLeast(1f)
        val titleMinHeight = 12f + 38f + 2f + 16f * fontScale
        val compactHeight = cardHeight < titleMinHeight
        val vPadPx = context.dpToPx(if (compactHeight) COMPACT_CONTENT_PADDING_DP else CONTENT_PADDING_DP)
        val hPadPx = context.dpToPx(8f)
        setViewPadding(R.id.mulic_mini_content, hPadPx, vPadPx, hPadPx, vPadPx)

        setImageViewBitmap(R.id.mulic_mini_artwork, getCookie9Bitmap(source))
        setImageViewBitmap(R.id.mulic_mini_play_background, cookie12MaskBitmap())

        val showMedium = width >= TITLE_MIN_WIDTH_DP
        val showFull = width >= FULL_MIN_WIDTH_DP
        val showTitle = showMedium && !compactHeight
        setViewVisibility(R.id.mulic_mini_title, if (showTitle) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.mulic_mini_shuffle, if (showFull) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.mulic_mini_previous, if (showMedium) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.mulic_mini_like, if (showMedium) View.VISIBLE else View.GONE)

        val header =
            if (showFull && frame.state.artist.isNotBlank()) {
                context.getString(R.string.widget_mini_title_artist, frame.state.title, frame.state.artist)
            } else {
                frame.state.title
            }
        setTextViewText(R.id.mulic_mini_title, header)

        bindShuffle(context, R.id.mulic_mini_shuffle, R.id.mulic_mini_shuffle_icon, frame.controls, tintColors = false)
        bindPrevious(context, R.id.mulic_mini_previous, R.id.mulic_mini_previous_icon, frame.controls)
        bindPlayPause(context, R.id.mulic_mini_play, R.id.mulic_mini_play_icon, frame.controls)
        bindNext(context, R.id.mulic_mini_next, R.id.mulic_mini_next_icon, frame.controls)
        bindLike(context, R.id.mulic_mini_like, R.id.mulic_mini_like_icon, frame.controls, frame.state.isLiked, tintColors = false)

        val schemes = frame.schemes
        setWidgetTint(context, R.id.mulic_mini_surface_background, schemes, ::widgetSurfaceRole)
        setWidgetTextColor(context, R.id.mulic_mini_title, schemes) { it.onSurface }
        setWidgetTint(context, R.id.mulic_mini_shuffle_icon, schemes) {
            if (frame.controls.isShuffleEnabled) it.primary else it.onSurfaceVariant
        }
        setWidgetTint(context, R.id.mulic_mini_previous_icon, schemes) { it.onSurface }
        setWidgetTint(context, R.id.mulic_mini_next_icon, schemes) { it.onSurface }
        setWidgetTint(context, R.id.mulic_mini_play_background, schemes) { it.primary }
        setWidgetTint(context, R.id.mulic_mini_play_icon, schemes) { it.onPrimary }
        setWidgetTint(context, R.id.mulic_mini_like_icon, schemes) {
            if (frame.state.isLiked) it.tertiary else it.onSurface
        }

        setBoolean(AndroidR.id.background, "setEnabled", true)
        setContentDescription(AndroidR.id.background, context.getString(R.string.app_name))
        setOnClickPendingIntent(AndroidR.id.background, openAppPendingIntent(context, 0))
    }
