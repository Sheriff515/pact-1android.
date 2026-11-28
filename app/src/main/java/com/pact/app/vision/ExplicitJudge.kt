package com.pact.app.vision

/**
 * Decides whether what the models saw counts as EXPLICIT SEXUAL CONTENT. Pure Kotlin (unit-tested).
 *
 * Design goal: precision first. These never trigger a block on their own:
 *   - the "sexy" class (swimwear, gym, dance, fashion, kissing, ordinary skin),
 *   - exposed breasts / buttocks alone (beach, art, medical, breastfeeding),
 *   - a single frame.
 * A block needs (a) two independent models agreeing, and (b) that agreement repeating across several
 * samples spread over time.
 */
data class FrameEvidence(
    /** GantMan classifier probabilities (full frame, or the strongest zoomed crop). */
    val porn: Float,
    val hentai: Float,
    val sexy: Float,
    /** Detector: best score for EXPOSED genitalia / anus. */
    val genital: Float,
    /** Detector: best score for exposed breast / buttocks (supporting evidence only). */
    val breastOrButt: Float,
    /** True when the detector actually ran on this frame (it only runs on candidate frames). */
    val detectorRan: Boolean,
    /** False when the detector model could not be loaded. */
    val detectorAvailable: Boolean
)

object ExplicitJudge {
    class Thresholds(
        val consensusPorn: Float, val consensusGenital: Float,
        val soloPorn: Float, val soloExposure: Float,
        val fallbackPorn: Float,
        val need: Int, val of: Int
    )

    /** level: 0 relaxed, 1 balanced, 2 strict. Even "strict" refuses to act on nudity or "sexy" alone. */
    fun thresholds(level: Int): Thresholds = when (level) {
        0 -> Thresholds(0.90f, 0.50f, 0.99f, 0.35f, 0.99f, need = 4, of = 5)
        2 -> Thresholds(0.65f, 0.30f, 0.93f, 0.30f, 0.90f, need = 2, of = 3)
        else -> Thresholds(0.80f, 0.40f, 0.97f, 0.35f, 0.96f, need = 3, of = 4)
    }

    /** Cheap gate: only frames the classifier finds suspicious are sent to the (costlier) detector. */
    fun isCandidate(porn: Float, hentai: Float): Boolean = maxOf(porn, hentai) >= 0.5f

    fun framePositive(e: FrameEvidence, level: Int): Boolean {
        val t = thresholds(level)
        val hentai = if (e.hentai >= 0.90f) e.hentai else 0f      // drawn content counts only when very sure
        val explicit = maxOf(e.porn, hentai)
        if (!e.detectorAvailable) return e.porn >= t.fallbackPorn   // single-model fallback: much higher bar
        if (!e.detectorRan) return false
        val consensus = explicit >= t.consensusPorn && e.genital >= t.consensusGenital
        val solo = e.porn >= t.soloPorn && (e.breastOrButt >= t.soloExposure || e.genital >= 0.20f)
        return consensus || solo
    }

    /** Requires enough positive samples, spread over time, among the most recent ones. */
    class SustainWindow(private val maxAgeMs: Long = 12_000) {
        private val frames = ArrayDeque<Pair<Long, Boolean>>()

        fun reset() = frames.clear()

        fun add(nowMs: Long, positive: Boolean, level: Int): Boolean {
            val t = thresholds(level)
            frames.addLast(nowMs to positive)
            while (frames.isNotEmpty() && nowMs - frames.first().first > maxAgeMs) frames.removeFirst()
            while (frames.size > t.of) frames.removeFirst()
            val pos = frames.filter { it.second }
            if (pos.size < t.need) return false
            val span = pos.last().first - pos.first().first
            return span >= 700L * (t.need - 1)
        }

        fun positives(): Int = frames.count { it.second }
        fun size(): Int = frames.size
    }
}
