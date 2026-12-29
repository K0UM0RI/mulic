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
import androidx.core.graphics.createBitmap
import com.metrolist.android.R

/** The song's artwork, or the Mulic note when nothing is playing or the artwork could not load. */
internal fun MulicWidgetFrame.artworkOrLogo(context: Context): Bitmap =
    artwork ?: createBitmap(LOGO_PX, LOGO_PX).also { bitmap ->
        AppCompatResources.getDrawable(context, R.drawable.mulic_widget_art)?.run {
            setBounds(0, 0, LOGO_PX, LOGO_PX)
            draw(Canvas(bitmap))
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
private const val FADE_START = 0.45f
