package com.yourstudio.filemaster.engine

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizerOptionsInterface
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.yourstudio.filemaster.domain.BarcodeKind
import kotlinx.coroutines.tasks.await
import java.io.IOException

// ================================================================ barcodes

object BarcodeRenderer {
    fun format(k: BarcodeKind): BarcodeFormat = when (k) {
        BarcodeKind.QR -> BarcodeFormat.QR_CODE; BarcodeKind.EAN13 -> BarcodeFormat.EAN_13; BarcodeKind.EAN8 -> BarcodeFormat.EAN_8
        BarcodeKind.UPCA -> BarcodeFormat.UPC_A; BarcodeKind.UPCE -> BarcodeFormat.UPC_E; BarcodeKind.Code128 -> BarcodeFormat.CODE_128
        BarcodeKind.Code39 -> BarcodeFormat.CODE_39; BarcodeKind.Code93 -> BarcodeFormat.CODE_93; BarcodeKind.ITF -> BarcodeFormat.ITF
        BarcodeKind.Codabar -> BarcodeFormat.CODABAR; BarcodeKind.DataMatrix -> BarcodeFormat.DATA_MATRIX
        BarcodeKind.PDF417 -> BarcodeFormat.PDF_417; BarcodeKind.Aztec -> BarcodeFormat.AZTEC
    }

    /**
     * The module grid (no scaling), so the picture can be drawn crisp at any size, including the
     * blank "quiet zone" scanners need. ZXing adds it for QR, PDF417 and linear codes but not for
     * Data Matrix or Aztec, so those get a 2-module border here.
     */
    fun matrix(kind: BarcodeKind, content: String): BitMatrix {
        val hints = mutableMapOf<EncodeHintType, Any>(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to if (kind.linear) 10 else 4)
        val raw = MultiFormatWriter().encode(content, format(kind), 0, 0, hints)
        val pad = if (kind == BarcodeKind.DataMatrix || kind == BarcodeKind.Aztec) 2 else 0
        if (pad == 0) return raw
        return BitMatrix(raw.width + 2 * pad, raw.height + 2 * pad).also { m ->
            for (y in 0 until raw.height) for (x in 0 until raw.width) if (raw.get(x, y)) m.set(x + pad, y + pad)
        }
    }

    /**
     * A black-on-white PNG-ready bitmap: whole pixels per module, a quiet zone, and for linear
     * codes the human-readable text underneath.
     */
    fun bitmap(kind: BarcodeKind, content: String, targetWidth: Int = 1200, showText: Boolean = true): Bitmap {
        val m = matrix(kind, content)
        val module = maxOf(1, targetWidth / m.width)
        val barHeight = if (kind.linear) maxOf(module * 60, targetWidth / 3) else m.height * module
        val textSize = if (kind.linear && showText) maxOf(24f, module * 9f) else 0f
        val w = m.width * module
        val h = barHeight + if (textSize > 0) (textSize * 1.6f).toInt() else 0
        val bmp = createBitmap(w, h)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val black = Paint().apply { color = Color.BLACK; isAntiAlias = false }
        for (x in 0 until m.width) {
            if (kind.linear) {
                if (m.get(x, m.height / 2)) c.drawRect((x * module).toFloat(), 0f, ((x + 1) * module).toFloat(), barHeight.toFloat(), black)
            } else for (y in 0 until m.height) {
                if (m.get(x, y)) c.drawRect((x * module).toFloat(), (y * module).toFloat(), ((x + 1) * module).toFloat(), ((y + 1) * module).toFloat(), black)
            }
        }
        if (textSize > 0) {
            val p = Paint().apply { color = Color.BLACK; this.textSize = textSize; textAlign = Paint.Align.CENTER; typeface = Typeface.MONOSPACE; isAntiAlias = true }
            c.drawText(content, w / 2f, barHeight + textSize * 1.2f, p)
        }
        return bmp
    }
}

// ================================================================ OCR

enum class OcrScript(val label: String) { Latin("Latin (English, Indonesian, French…)"), Devanagari("Devanagari (Hindi, Marathi…)"), Chinese("Chinese"), Japanese("Japanese"), Korean("Korean") }

/**
 * On-device text recognition with ML Kit through Google Play services. Images aren't uploaded.
 * The recogniser for each script is downloaded by Play services the first time it's used.
 */
object OcrEngine {
    private fun options(s: OcrScript): TextRecognizerOptionsInterface = when (s) {
        OcrScript.Latin -> TextRecognizerOptions.DEFAULT_OPTIONS
        OcrScript.Devanagari -> DevanagariTextRecognizerOptions.Builder().build()
        OcrScript.Chinese -> ChineseTextRecognizerOptions.Builder().build()
        OcrScript.Japanese -> JapaneseTextRecognizerOptions.Builder().build()
        OcrScript.Korean -> KoreanTextRecognizerOptions.Builder().build()
    }

    /** Recognised text with line breaks between lines and a blank line between blocks. */
    suspend fun recognise(context: Context, uri: Uri, script: OcrScript): String {
        val image = try { InputImage.fromFilePath(context, uri) } catch (e: IOException) { throw IOException("Couldn't open that image", e) }
        val client = TextRecognition.getClient(options(script))
        try {
            val result = client.process(image).await()
            return result.textBlocks.joinToString("\n\n") { b -> b.lines.joinToString("\n") { it.text } }
        } catch (e: MlKitException) {
            throw IOException(if (e.errorCode == MlKitException.UNAVAILABLE) "The ${script.name} text model is still downloading through Google Play services. Try again in a minute."
                else "Text recognition failed: ${e.message}", e)
        } finally { client.close() }
    }
}
