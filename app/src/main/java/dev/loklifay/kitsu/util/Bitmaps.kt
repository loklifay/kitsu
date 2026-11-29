package dev.loklifay.kitsu.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

/**
 * Decodes downsampled to roughly [maxSize]; a 6000×6000 cover is 144 MB as ARGB_8888, enough to exhaust
 * memory in an artwork pass.
 */
internal fun decodeSampledBitmap(bytes: ByteArray, maxSize: Int): Bitmap? =
    decodeSampled(maxSize) { options -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) }

internal fun decodeSampledBitmap(file: File, maxSize: Int): Bitmap? =
    decodeSampled(maxSize) { options -> BitmapFactory.decodeFile(file.path, options) }

/** [uri] is opened twice (bounds, then pixels) as a stream cannot rewind. */
internal fun decodeSampledBitmap(context: Context, uri: Uri, maxSize: Int): Bitmap? =
    decodeSampled(maxSize) { options ->
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

private inline fun decodeSampled(maxSize: Int, decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    var width = bounds.outWidth
    var height = bounds.outHeight
    while (width / 2 >= maxSize && height / 2 >= maxSize) {
        width /= 2
        height /= 2
        sampleSize *= 2
    }
    return decode(BitmapFactory.Options().apply { inSampleSize = sampleSize })
}

/**
 * Shrinks [bitmap] so its longest side is at most [maxSize]. Returns the original when it already
 * fits, so callers must compare by identity before recycling.
 */
internal fun scaleToMax(bitmap: Bitmap, maxSize: Int): Bitmap {
    val longest = maxOf(bitmap.width, bitmap.height)
    if (longest <= maxSize) return bitmap
    val ratio = maxSize.toFloat() / longest
    return Bitmap.createScaledBitmap(
        bitmap,
        (bitmap.width * ratio).toInt().coerceAtLeast(1),
        (bitmap.height * ratio).toInt().coerceAtLeast(1),
        true,
    )
}

/** `WEBP_LOSSY` exists from API 30; below it the deprecated `WEBP` is the same lossy encoder at quality < 100. */
@Suppress("DEPRECATION")
internal fun Bitmap.compressWebp(quality: Int, out: OutputStream): Boolean {
    val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        Bitmap.CompressFormat.WEBP
    }
    return compress(format, quality, out)
}

/** Shrinks to [maxSize], encodes, and recycles both bitmaps. */
internal fun Bitmap.encodeScaled(maxSize: Int, format: Bitmap.CompressFormat, quality: Int): ByteArray {
    val scaled = scaleToMax(this, maxSize)
    val out = ByteArrayOutputStream()
    scaled.compress(format, quality, out)
    if (scaled !== this) scaled.recycle()
    recycle()
    return out.toByteArray()
}

/** Draws the centre crop of [bitmap] with [target]'s proportions into [target]. */
internal fun Canvas.drawCentreCropped(bitmap: Bitmap, target: Rect, paint: Paint? = FILTERED) {
    val targetRatio = target.width().toFloat() / target.height()
    val sourceRatio = bitmap.width.toFloat() / bitmap.height
    val source = if (sourceRatio > targetRatio) {
        val width = (bitmap.height * targetRatio).toInt()
        val left = (bitmap.width - width) / 2
        Rect(left, 0, left + width, bitmap.height)
    } else {
        val height = (bitmap.width / targetRatio).toInt()
        val top = (bitmap.height - height) / 2
        Rect(0, top, bitmap.width, top + height)
    }
    drawBitmap(bitmap, source, target, paint)
}

/** A new [size] px square of the bitmap's centre; the receiver stays the caller's to recycle. */
internal fun Bitmap.centreCroppedSquare(size: Int): Bitmap {
    val square = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    Canvas(square).drawCentreCropped(this, Rect(0, 0, size, size))
    return square
}

private val FILTERED = Paint(Paint.FILTER_BITMAP_FLAG)
