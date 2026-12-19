package com.quill.punchlock.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File

/**
 * 1.0.8: receipt images and on-device text reading.
 * Receipt images are kept ONLY in the app's private storage on this phone
 * (files/receipts). Nothing is uploaded anywhere; the bundled ML Kit text recognizer
 * runs entirely on the phone and needs no network.
 */
object ReceiptStore {
    fun dir(context: Context): File = File(context.filesDir, "receipts").apply { mkdirs() }

    fun newCaptureFile(context: Context): File = File(dir(context), "capture-\${System.currentTimeMillis()}.jpg")

    fun fileFor(context: Context, name: String?): File? =
        if (name.isNullOrBlank()) null else File(dir(context), name).takeIf { it.isFile }

    /** Copies [src] to a permanent receipt file named after the expense. Returns the file name. */
    fun keep(context: Context, src: File, expenseId: String): String? = try {
        val name = "receipt-$expenseId.jpg"
        val dst = File(dir(context), name)
        if (src.absolutePath != dst.absolutePath) src.copyTo(dst, overwrite = true)
        name
    } catch (_: Exception) {
        null
    }

    fun delete(context: Context, name: String?) {
        try { fileFor(context, name)?.delete() } catch (_: Exception) {}
    }

    /** Loads a downscaled, upright bitmap for showing a thumbnail. */
    fun thumbnail(file: File, maxSide: Int = 1200): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        if (bmp == null) null else rotateUpright(bmp, file)
    } catch (_: Exception) {
        null
    }

    private fun rotateUpright(bmp: Bitmap, file: File): Bitmap {
        val deg = try {
            when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: Exception) { 0f }
        if (deg == 0f) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg) }, true)
    }

    /** Reads the text in [file] on the phone. [done] gets the text, or null if reading failed. */
    fun readText(context: Context, file: File, done: (String?) -> Unit) {
        try {
            val image = InputImage.fromFilePath(context, android.net.Uri.fromFile(file))
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    val lines = result.textBlocks.flatMap { it.lines }
                        .sortedWith(compareBy({ it.boundingBox?.top ?: 0 }, { it.boundingBox?.left ?: 0 }))
                    done(lines.joinToString("\n") { it.text })
                }
                .addOnFailureListener { done(null) }
        } catch (_: Exception) {
            done(null)
        }
    }
}
