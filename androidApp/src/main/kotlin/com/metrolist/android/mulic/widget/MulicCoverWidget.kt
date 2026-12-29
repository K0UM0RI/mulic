package com.metrolist.android.mulic.widget

import android.content.Context
import android.widget.RemoteViews
import com.metrolist.android.R

private const val CARD_RADIUS_DP = 24f

/** The song cover as one big play/pause button, showing only the cover at all times. */
internal fun renderCoverWidget(
    context: Context,
    width: Int,
    height: Int,
    frame: MulicWidgetFrame,
): RemoteViews =
    RemoteViews(context.packageName, R.layout.mulic_cover_widget).apply {
        val side = minOf(width, height).coerceAtLeast(1).toFloat()
        centerCard(context, width, height, side, side)

        val sidePx = context.dpToPx(side).coerceIn(1, MULIC_WIDGET_ARTWORK_PX)
        val radius = CARD_RADIUS_DP / side * sidePx
        val cover = roundedArtwork(frame.artworkOrLogo(context), sidePx, radius)
        setImageViewBitmap(R.id.mulic_cover_artwork, cover)
        bindPlayPause(context, android.R.id.background, null, frame.controls)
    }
