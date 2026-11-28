package com.pact.app.vision

/** One detection from the NudeNet 320n model. */
class NudeDet(val classId: Int, val score: Float, val cx: Float, val cy: Float, val w: Float, val h: Float)

/**
 * Decodes the raw NudeNet-320n (YOLOv8) output, laid out as [22][N]: rows 0..3 = box (cx, cy, w, h),
 * rows 4..21 = the 18 class scores. Pure Kotlin.
 */
object NudeNetDecoder {
    const val FEMALE_GENITALIA_EXPOSED = 4
    const val BUTTOCKS_EXPOSED = 2
    const val FEMALE_BREAST_EXPOSED = 3
    const val ANUS_EXPOSED = 6
    const val MALE_GENITALIA_EXPOSED = 14
    const val NUM_CLASSES = 18

    fun decode(out: Array<FloatArray>, scoreThreshold: Float = 0.20f): List<NudeDet> {
        if (out.size < 4 + NUM_CLASSES) return emptyList()
        val n = out[0].size
        val dets = ArrayList<NudeDet>()
        for (i in 0 until n) {
            var best = -1
            var bestScore = scoreThreshold
            for (c in 0 until NUM_CLASSES) {
                val s = out[4 + c][i]
                if (s >= bestScore) { bestScore = s; best = c }
            }
            if (best >= 0) dets.add(NudeDet(best, bestScore, out[0][i], out[1][i], out[2][i], out[3][i]))
        }
        return dets
    }

    fun genitalScore(d: List<NudeDet>): Float =
        d.filter { it.classId == FEMALE_GENITALIA_EXPOSED || it.classId == MALE_GENITALIA_EXPOSED || it.classId == ANUS_EXPOSED }
            .maxOfOrNull { it.score } ?: 0f

    fun breastOrButtScore(d: List<NudeDet>): Float =
        d.filter { it.classId == FEMALE_BREAST_EXPOSED || it.classId == BUTTOCKS_EXPOSED }
            .maxOfOrNull { it.score } ?: 0f
}
