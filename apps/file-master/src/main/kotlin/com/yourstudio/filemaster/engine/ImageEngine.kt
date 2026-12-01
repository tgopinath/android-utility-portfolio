package com.yourstudio.filemaster.engine

import android.content.ContentResolver
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.yourstudio.filemaster.domain.Dim
import com.yourstudio.filemaster.domain.ImageMath
import java.io.File
import java.io.IOException
import java.io.InputStream

enum class ImageFormat(val label: String, val ext: String, val mime: String, val lossy: Boolean) {
    JPEG("JPEG", "jpg", "image/jpeg", true), WEBP("WebP", "webp", "image/webp", true), PNG("PNG", "png", "image/png", false);

    @Suppress("DEPRECATION")
    fun compressFormat(): Bitmap.CompressFormat = when (this) {
        JPEG -> Bitmap.CompressFormat.JPEG
        PNG -> Bitmap.CompressFormat.PNG
        WEBP -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
    }
}

/** One EXIF field shown in the Metadata Viewer. */
data class MetaField(val label: String, val value: String)

data class ImageMeta(
    val size: Dim?,
    val fields: List<MetaField>,
    val latLng: DoubleArray?,
    val dateTaken: String?,
)

/**
 * Image decoding and encoding. Photos are turned upright using their EXIF orientation, and
 * decoded with subsampling so a 50 MP photo doesn't need 200 MB of memory.
 */
object ImageEngine {
    fun interface Source { fun open(): InputStream }

    fun source(resolver: ContentResolver, uri: Uri) = Source { resolver.openInputStream(uri) ?: throw IOException("Can't open the file") }
    fun source(file: File) = Source { file.inputStream() }

    /** EXIF rotation in degrees (0 when unknown). */
    fun rotation(src: Source): Int = runCatching { src.open().use { ExifInterface(it).rotationDegrees } }.getOrDefault(0)

    /** Pixel size as displayed (rotation applied), without decoding the image. */
    fun dimensions(src: Source): Dim? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        src.open().use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        return if (rotation(src) % 180 != 0) Dim(o.outHeight, o.outWidth) else Dim(o.outWidth, o.outHeight)
    }

    /**
     * Decodes upright and scaled to exactly [target] (or to fit within [maxSide] when target is null).
     * Throws a readable IOException for files that aren't images or are too large.
     */
    fun decode(src: Source, target: Dim? = null, maxSide: Int = 4096): Bitmap {
        val full = dimensions(src) ?: throw IOException("This file isn't an image Android can read")
        if (full.w.toLong() * full.h > ImageMath.MAX_PIXELS) throw IOException("This image is too large (${full.megapixels.toInt()} MP)")
        val want = target ?: ImageMath.fitWithin(full, Dim(maxSide, maxSide))
        val rot = rotation(src)
        // Sample size works on the stored (unrotated) orientation.
        val stored = if (rot % 180 != 0) Dim(full.h, full.w) else full
        val wantStored = if (rot % 180 != 0) Dim(want.h, want.w) else want
        val opts = BitmapFactory.Options().apply { inSampleSize = ImageMath.sampleSize(stored, wantStored) }
        val raw = src.open().use { BitmapFactory.decodeStream(it, null, opts) } ?: throw IOException("This file isn't an image Android can read")
        val m = Matrix()
        if (rot != 0) m.postRotate(rot.toFloat())
        val rotatedW = if (rot % 180 != 0) raw.height else raw.width
        val rotatedH = if (rot % 180 != 0) raw.width else raw.height
        m.postScale(want.w.toFloat() / rotatedW, want.h.toFloat() / rotatedH)
        if (m.isIdentity) return raw
        val out = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        if (out !== raw) raw.recycle()
        return out
    }

    /** Writes [bmp] as [format]. JPEG has no transparency, so transparent pixels become white. */
    fun encode(bmp: Bitmap, format: ImageFormat, quality: Int, out: File) {
        val toWrite = if (format == ImageFormat.JPEG && bmp.hasAlpha()) {
            createBitmap(bmp.width, bmp.height).also { c ->
                Canvas(c).apply { drawColor(Color.WHITE); drawBitmap(bmp, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG)) }
            }
        } else bmp
        try {
            out.outputStream().use { if (!toWrite.compress(format.compressFormat(), quality.coerceIn(1, 100), it)) throw IOException("Couldn't encode the image") }
        } finally { if (toWrite !== bmp) toWrite.recycle() }
    }

    /** Guesses the right output format for an input MIME type (PNG stays PNG to keep transparency). */
    fun formatFor(mime: String): ImageFormat = when {
        mime.contains("png") -> ImageFormat.PNG
        mime.contains("webp") -> ImageFormat.WEBP
        else -> ImageFormat.JPEG
    }

    // ---------------------------------------------------------------- metadata

    private val tags = listOf(
        ExifInterface.TAG_MAKE to "Camera make", ExifInterface.TAG_MODEL to "Camera model", ExifInterface.TAG_LENS_MODEL to "Lens",
        ExifInterface.TAG_DATETIME_ORIGINAL to "Date taken", ExifInterface.TAG_DATETIME to "Date modified",
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL to "Time zone", ExifInterface.TAG_EXPOSURE_TIME to "Exposure",
        ExifInterface.TAG_F_NUMBER to "Aperture", ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY to "ISO",
        ExifInterface.TAG_FOCAL_LENGTH to "Focal length", ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM to "Focal length (35 mm)",
        ExifInterface.TAG_FLASH to "Flash", ExifInterface.TAG_WHITE_BALANCE to "White balance", ExifInterface.TAG_ORIENTATION to "Orientation",
        ExifInterface.TAG_SOFTWARE to "Software", ExifInterface.TAG_ARTIST to "Artist", ExifInterface.TAG_COPYRIGHT to "Copyright",
        ExifInterface.TAG_IMAGE_DESCRIPTION to "Description", ExifInterface.TAG_X_RESOLUTION to "Resolution",
        ExifInterface.TAG_GPS_ALTITUDE to "Altitude",
    )

    /** EXIF tags that reveal where a photo was taken. */
    val locationTags = listOf(
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_AREA_INFORMATION, ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
        ExifInterface.TAG_GPS_SPEED, ExifInterface.TAG_GPS_SPEED_REF, ExifInterface.TAG_GPS_DEST_LATITUDE, ExifInterface.TAG_GPS_DEST_LONGITUDE,
    )

    fun metadata(src: Source): ImageMeta {
        val size = runCatching { dimensions(src) }.getOrNull()
        val exif = runCatching { src.open().use { ExifInterface(it) } }.getOrNull() ?: return ImageMeta(size, emptyList(), null, null)
        val fields = tags.mapNotNull { (tag, label) -> exif.getAttribute(tag)?.takeIf { it.isNotBlank() }?.let { MetaField(label, pretty(tag, it, exif)) } }
        return ImageMeta(size, fields, exif.latLong, exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif.getAttribute(ExifInterface.TAG_DATETIME))
    }

    private fun pretty(tag: String, raw: String, exif: ExifInterface): String = when (tag) {
        ExifInterface.TAG_EXPOSURE_TIME -> raw.toDoubleOrNull()?.let { if (it < 1 && it > 0) "1/${(1 / it).toInt()} s" else "$it s" } ?: raw
        ExifInterface.TAG_F_NUMBER -> "f/" + raw
        ExifInterface.TAG_FOCAL_LENGTH -> exif.getAttributeDouble(tag, 0.0).takeIf { it > 0 }?.let { "%.1f mm".format(it) } ?: raw
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM -> "$raw mm"
        ExifInterface.TAG_GPS_ALTITUDE -> exif.getAltitude(0.0).let { "%.0f m".format(it) }
        ExifInterface.TAG_FLASH -> if ((raw.toIntOrNull() ?: 0) and 1 == 1) "Fired" else "Did not fire"
        ExifInterface.TAG_WHITE_BALANCE -> if (raw == "0") "Auto" else "Manual"
        ExifInterface.TAG_ORIENTATION -> when (raw.toIntOrNull()) { 1 -> "Normal"; 3 -> "Rotated 180°"; 6 -> "Rotated 90°"; 8 -> "Rotated 270°"; 2, 4, 5, 7 -> "Mirrored"; else -> raw }
        else -> raw
    }

    /** Removes location tags from a JPEG/PNG/WebP copy in place. Returns false for formats ExifInterface can't write. */
    fun stripLocation(file: File): Boolean = runCatching {
        val exif = ExifInterface(file)
        locationTags.forEach { exif.setAttribute(it, null) }
        exif.saveAttributes()
        true
    }.getOrDefault(false)
}
