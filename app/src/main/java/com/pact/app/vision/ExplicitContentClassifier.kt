package com.pact.app.vision

import android.content.Context
import android.graphics.Bitmap
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import org.tensorflow.lite.Interpreter

/**
 * On-device image classifier (MobileNetV2, GantMan "nsfw_model", MIT licence).
 * Classes: 0 drawings, 1 hentai, 2 neutral, 3 porn, 4 sexy. Published validation accuracy is about 92%.
 * On its own it is NOT precise enough to block anything (it confuses nudity, swimwear and sex), so PACT
 * only acts when the NudeNet detector agrees and the agreement is sustained (see ExplicitJudge).
 */
class ExplicitContentClassifier(private val ctx: Context) {
    private var interpreter: Interpreter? = null
    @Volatile var loadError: String? = null
        private set
    private val input: ByteBuffer = ByteBuffer.allocateDirect(SIZE * SIZE * 3 * 4).order(ByteOrder.nativeOrder())
    private val pixels = IntArray(SIZE * SIZE)

    @Synchronized
    fun ensureLoaded(): Boolean {
        if (interpreter != null) return true
        if (loadError != null) return false
        return try {
            val afd = ctx.assets.openFd(MODEL_ASSET)
            val channel = FileInputStream(afd.fileDescriptor).channel
            val buf = channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
            interpreter = Interpreter(buf, Interpreter.Options().apply { setNumThreads(2) })
            true
        } catch (e: Throwable) {
            loadError = e.javaClass.simpleName + ": " + (e.message ?: "")
            false
        }
    }

    /** [bmp] must already be SIZE x SIZE (224x224) ARGB_8888. Returns 5 probabilities or null. */
    @Synchronized
    fun classify(bmp: Bitmap): FloatArray? {
        val it = interpreter ?: return null
        bmp.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        input.rewind()
        for (p in pixels) {
            input.putFloat(((p shr 16) and 0xFF) / 255f)
            input.putFloat(((p shr 8) and 0xFF) / 255f)
            input.putFloat((p and 0xFF) / 255f)
        }
        input.rewind()
        val out = Array(1) { FloatArray(5) }
        return try { it.run(input, out); out[0] } catch (_: Throwable) { null }
    }

    companion object {
        const val SIZE = 224
        private const val MODEL_ASSET = "nsfw_mobilenet_v2.tflite"

        // class indices of the bundled model: drawings, hentai, neutral, porn, sexy
        const val DRAWINGS = 0
        const val HENTAI = 1
        const val NEUTRAL = 2
        const val PORN = 3
        const val SEXY = 4
    }
}
