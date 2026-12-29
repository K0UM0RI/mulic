package com.metrolist.android.mulic.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.view.View
import android.widget.RemoteViews
import com.metrolist.android.R

private const val CARD_RADIUS_DP = 24f
private const val BADGE_MAX_DP = 52f
private const val BADGE_FRACTION = 0.42f
private const val BADGE_ICON_FRACTION = 0.6f
private val PAUSED_SCRIM = Color.argb(115, 0, 0, 0)

/** The song cover as one big play/pause button. It dims and shows a play badge while paused. */
internal fun renderCoverWidget(
    context: Context,
    width: Int,
    height: Int,
    frame: MulicWidgetFrame,
): RemoteViews =
    RemoteViews(context.packageName, R.layout.mulic_cover_widget).apply {
        val side = minOf(width, height).coerceAtLeast(1).toFloat()
        centerCard(context, width, height, side, side)

        // Without artwork the Mulic note stays clear, since the badge would cover it.
        val showBadge = !frame.controls.playbackRequested && frame.artwork != null
        val sidePx = context.dpToPx(side).coerceIn(1, MULIC_WIDGET_ARTWORK_PX)
        val radius = CARD_RADIUS_DP / side * sidePx
        val cover = roundedArtwork(frame.artworkOrLogo(context), sidePx, radius)
        // SRC_ATOP keeps the scrim inside the rounded corners.
        if (showBadge) Canvas(cover).drawColor(PAUSED_SCRIM, PorterDuff.Mode.SRC_ATOP)
        setImageViewBitmap(R.id.mulic_cover_artwork, cover)
        setViewVisibility(R.id.mulic_cover_badge, if (showBadge) View.VISIBLE else View.GONE)
        val badge = minOf(BADGE_MAX_DP, side * BADGE_FRACTION)
        val badgeInset = context.dpToPx((side - badge) / 2f)
        val iconInset = context.dpToPx((side - badge * BADGE_ICON_FRACTION) / 2f)
        setViewPadding(R.id.mulic_cover_badge_background, badgeInset, badgeInset, badgeInset, badgeInset)
        setViewPadding(R.id.mulic_cover_badge_icon, iconInset, iconInset, iconInset, iconInset)
        bindPlayPause(context, android.R.id.background, null, frame.controls)
    }
