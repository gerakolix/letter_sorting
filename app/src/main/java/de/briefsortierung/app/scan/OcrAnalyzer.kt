package de.briefsortierung.app.scan

import android.annotation.SuppressLint
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import de.briefsortierung.app.match.OcrLine

/**
 * Reads text off the live camera feed.
 *
 * Runs on-device with the bundled ML Kit Latin model — no network, no Play Services, nothing
 * leaves the phone. Recognition is throttled rather than run on every frame: a phone camera
 * delivers 30 frames a second, recognition takes tens of milliseconds, and four or five
 * readings a second is already more than the stabiliser needs to make a confident decision.
 * Frames arriving while a recognition is in flight are dropped immediately, which keeps the
 * preview smooth and the battery from draining through a morning's mail round.
 */
class OcrAnalyzer(
    private val minIntervalMs: Long = 220,
    private val onLines: (List<OcrLine>) -> Unit
) : ImageAnalysis.Analyzer {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    @Volatile
    private var busy = false
    private var lastRunAt = 0L

    @SuppressLint("UnsafeOptInUsageError")
    override fun analyze(proxy: ImageProxy) {
        val mediaImage = proxy.image
        val now = SystemClock.uptimeMillis()
        if (mediaImage == null || busy || now - lastRunAt < minIntervalMs) {
            proxy.close()
            return
        }
        busy = true
        lastRunAt = now

        // If process() throws synchronously — which it does once the recogniser has been closed
        // — the frame must still be released. Otherwise CameraX runs out of image buffers and
        // the preview silently freezes with no error anywhere.
        try {
            val image = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
            recognizer.process(image)
                .addOnSuccessListener { text -> onLines(text.toOcrLines()) }
                .addOnFailureListener { onLines(emptyList()) }
                .addOnCompleteListener {
                    busy = false
                    proxy.close()
                }
        } catch (error: Throwable) {
            busy = false
            proxy.close()
        }
    }

    fun close() {
        recognizer.close()
    }
}

/**
 * Flattens the recognised text into lines with their position on the image. The geometry is
 * what lets the address parser tell a sender block near the top from the recipient block
 * further down.
 */
private fun com.google.mlkit.vision.text.Text.toOcrLines(): List<OcrLine> =
    textBlocks.flatMap { block ->
        block.lines.map { line ->
            val box = line.boundingBox
            OcrLine(
                text = line.text,
                top = box?.top?.toFloat() ?: 0f,
                bottom = box?.bottom?.toFloat() ?: 0f,
                left = box?.left?.toFloat() ?: 0f,
                height = box?.height()?.toFloat() ?: 0f
            )
        }
    }
