package com.pact.app.vision

import android.content.Context
import android.graphics.Bitmap

/**
 * Turns one screenshot into [FrameEvidence]. Cost control: the cheap classifier looks at every sampled
 * frame; the detector (and zoomed crops) only run when the classifier already finds the frame suspicious.
 */
class SceneAnalyzer(ctx: Context) {
    val classifier = ExplicitContentClassifier(ctx)
    val detector = NudeDetector(ctx)

    val ready: Boolean get() = classifier.ensureLoaded()

    /** [full] = full-resolution screenshot (software ARGB), [small] = the same scaled to 224x224. */
    fun analyze(full: Bitmap, small: Bitmap): FrameEvidence? {
        if (!classifier.ensureLoaded()) { DetectionDiag.classifierError = classifier.loadError; return null }
        val s = classifier.classify(small) ?: return null
        var porn = s[ExplicitContentClassifier.PORN]
        var hentai = s[ExplicitContentClassifier.HENTAI]
        val sexy = s[ExplicitContentClassifier.SEXY]
        val detectorOk = detector.ensureLoaded()
        DetectionDiag.detectorLoaded = detectorOk
        DetectionDiag.detectorError = detector.loadError
        var genital = 0f
        var bb = 0f
        var ran = false
        if (detectorOk && ExplicitJudge.isCandidate(porn, hentai)) {
            ran = true
            for (crop in squareCrops(full)) {
                // detector at 320x320 on a zoomed square crop (much more detail than the whole tall screen)
                val d320 = Bitmap.createScaledBitmap(crop, NudeDetector.SIZE, NudeDetector.SIZE, true)
                val dets = detector.detect(d320)
                if (d320 !== crop) d320.recycle()
                genital = maxOf(genital, NudeNetDecoder.genitalScore(dets))
                bb = maxOf(bb, NudeNetDecoder.breastOrButtScore(dets))
                // classifier on the same crop
                val c224 = Bitmap.createScaledBitmap(crop, ExplicitContentClassifier.SIZE, ExplicitContentClassifier.SIZE, true)
                classifier.classify(c224)?.let {
                    porn = maxOf(porn, it[ExplicitContentClassifier.PORN])
                    hentai = maxOf(hentai, it[ExplicitContentClassifier.HENTAI])
                }
                if (c224 !== crop) c224.recycle()
                crop.recycle()
            }
        }
        return FrameEvidence(porn, hentai, sexy, genital, bb, ran, detectorOk)
    }

    /** Two overlapping square crops along the long side of the screen (video is rarely only at the edge). */
    private fun squareCrops(full: Bitmap): List<Bitmap> {
        val w = full.width
        val h = full.height
        val side = minOf(w, h)
        val out = ArrayList<Bitmap>(2)
        if (h >= w) {
            val room = h - side
            for (f in floatArrayOf(0.25f, 0.75f)) out.add(Bitmap.createBitmap(full, 0, (room * f).toInt(), side, side))
        } else {
            val room = w - side
            for (f in floatArrayOf(0.25f, 0.75f)) out.add(Bitmap.createBitmap(full, (room * f).toInt(), 0, side, side))
        }
        return out
    }
}

/** Last decision, shown in Settings so false positives / misses can be understood and tuned. */
object DetectionDiag {
    @Volatile var lastPackage: String = ""
    @Volatile var lastEvidence: FrameEvidence? = null
    @Volatile var lastPositive: Boolean = false
    @Volatile var windowPositives: Int = 0
    @Volatile var windowSize: Int = 0
    @Volatile var lastAt: Long = 0
    @Volatile var protectedScreens: Int = 0   // screenshots Android refused (secure windows / rate limit)
    @Volatile var scansDone: Int = 0
    @Volatile var classifierError: String? = null
    @Volatile var detectorError: String? = null
    @Volatile var detectorLoaded: Boolean = false
}
