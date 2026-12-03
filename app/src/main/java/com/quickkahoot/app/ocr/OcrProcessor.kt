package com.quickkahoot.app.ocr

import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class OcrProcessor {

    private val recognizer: TextRecognizer =
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /**
     * Pre-initializes ML Kit native libraries before the first user capture.
     */
    fun warmUp() {
        val dummy = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        recognizer.process(InputImage.fromBitmap(dummy, 0))
            .addOnCompleteListener {
                dummy.recycle()
            }
    }

    suspend fun extractText(bitmap: Bitmap): String = suspendCancellableCoroutine { cont ->
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { result ->
                if (cont.isActive) {
                    cont.resume(formatStructuredText(result))
                }
            }
            .addOnFailureListener { e ->
                if (cont.isActive) {
                    cont.resumeWithException(e)
                }
            }
    }

    fun close() {
        recognizer.close()
    }

    companion object {
        fun formatStructuredText(result: Text): String {
            if (result.textBlocks.isEmpty()) return ""
            val sortedBlocks = result.textBlocks.sortedWith(
                compareBy<Text.TextBlock>(
                    { (it.boundingBox?.top ?: 0) / 40 },
                    { it.boundingBox?.left ?: 0 }
                )
            )
            return sortedBlocks.joinToString("\n") { block ->
                block.text.trim()
            }.trim()
        }
    }
}
