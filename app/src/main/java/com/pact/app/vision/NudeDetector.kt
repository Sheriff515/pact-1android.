package com.pact.app.vision

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.nio.FloatBuffer

/**
 * NudeNet 320n (YOLOv8, ONNX) - finds EXPOSED genitalia / anus / breasts / buttocks.
 * Licence: AGPL-3.0 (notAI-tech/NudeNet). Runs on-device only. Used as the second opinion that must agree
 * with the image classifier before PACT acts.
 */
class NudeDetector(private val ctx: Context) {
    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var inputName: String = "images"
    @Volatile var loadError: String? = null
        private set

    @Synchronized
    fun ensureLoaded(): Boolean {
        if (session != null) return true
        if (loadError != null) return false
        return try {
            val e = OrtEnvironment.getEnvironment()
            val bytes = ctx.assets.open(MODEL_ASSET).use { it.readBytes() }
            val opts = OrtSession.SessionOptions()
            opts.setIntraOpNumThreads(2)
            val s = e.createSession(bytes, opts)
            inputName = s.inputNames.first()
            env = e
            session = s
            true
        } catch (t: Throwable) {
            loadError = t.javaClass.simpleName + ": " + (t.message ?: "")
            false
        }
    }

    /** [sq] must be exactly SIZE x SIZE. Returns detections with score >= 0.20. */
    @Synchronized
    fun detect(sq: Bitmap): List<NudeDet> {
        val s = session ?: return emptyList()
        val e = env ?: return emptyList()
        return try {
            val n = SIZE * SIZE
            val px = IntArray(n)
            sq.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
            val buf = FloatBuffer.allocate(3 * n)
            for (i in 0 until n) {
                val p = px[i]
                buf.put(i, ((p shr 16) and 0xFF) / 255f)
                buf.put(n + i, ((p shr 8) and 0xFF) / 255f)
                buf.put(2 * n + i, (p and 0xFF) / 255f)
            }
            OnnxTensor.createTensor(e, buf, longArrayOf(1, 3, SIZE.toLong(), SIZE.toLong())).use { input ->
                s.run(mapOf(inputName to input)).use { res ->
                    @Suppress("UNCHECKED_CAST")
                    val arr = res.get(0).value as Array<Array<FloatArray>>
                    NudeNetDecoder.decode(arr[0], 0.20f)
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    companion object {
        const val SIZE = 320
        private const val MODEL_ASSET = "nudenet_320n.onnx"
    }
}
