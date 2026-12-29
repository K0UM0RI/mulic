package com.metrolist.android.mulic.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import com.metrolist.android.R
import kotlin.math.roundToInt

/** The song's artwork, or a themed note placeholder matching the current app color scheme. */
internal fun MulicWidgetFrame.artworkOrLogo(context: Context): Bitmap =
    artwork ?: createBitmap(LOGO_PX, LOGO_PX).also { bitmap ->
        val canvas = Canvas(bitmap)
        val scheme = schemes.current(context)
        canvas.drawColor(scheme.primaryContainer.toArgb())
        AppCompatResources.getDrawable(context, R.drawable.ic_launcher_foreground)?.mutate()?.let { glyph ->
            glyph.setTint(scheme.onPrimaryContainer.toArgb())
            val iconSize = (LOGO_PX * LOGO_ICON_SCALE).roundToInt()
            val inset = (LOGO_PX - iconSize) / 2
            glyph.setBounds(inset, inset, inset + iconSize, inset + iconSize)
            glyph.draw(canvas)
        }
    }

/** Center-crops [source] into a rounded card. */
internal fun roundedArtwork(
    source: Bitmap,
    size: Int,
    radius: Float,
): Bitmap =
    createBitmap(size, size).also { output ->
        val bounds = RectF(0f, 0f, size.toFloat(), size.toFloat())
        Canvas(output).drawRoundRect(bounds, radius, radius, artworkPaint(source, size, size))
    }

/** Artwork for the left edge of a card: rounded on the left and dissolving into the card on the right. */
internal fun fadingArtwork(
    source: Bitmap,
    width: Int,
    height: Int,
    radius: Float,
): Bitmap =
    createBitmap(width, height).also { output ->
        val canvas = Canvas(output)
        val bounds = RectF(0f, 0f, width.toFloat(), height.toFloat())
        val corners = floatArrayOf(radius, radius, 0f, 0f, 0f, 0f, radius, radius)
        canvas.drawPath(Path().apply { addRoundRect(bounds, corners, Path.Direction.CW) }, artworkPaint(source, width, height))
        val fade =
            Paint().apply {
                shader =
                    LinearGradient(width * FADE_START, 0f, width.toFloat(), 0f, Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
        canvas.drawRect(bounds, fade)
    }

private fun artworkPaint(
    source: Bitmap,
    width: Int,
    height: Int,
): Paint {
    val scale = maxOf(width.toFloat() / source.width, height.toFloat() / source.height)
    val matrix =
        Matrix().apply {
            setScale(scale, scale)
            postTranslate((width - source.width * scale) / 2f, (height - source.height * scale) / 2f)
        }
    return Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
    }
}

private const val LOGO_PX = 320
private const val LOGO_ICON_SCALE = 0.9f
private const val FADE_START = 0.45f
