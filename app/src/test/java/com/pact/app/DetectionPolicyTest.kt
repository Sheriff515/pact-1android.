package com.pact.app

import com.pact.app.core.BrowserSupport
import com.pact.app.core.Escalation
import com.pact.app.core.SocialApps
import com.pact.app.core.Suspicion
import com.pact.app.vision.ExplicitJudge
import com.pact.app.vision.FrameEvidence
import com.pact.app.vision.NudeNetDecoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectionPolicyTest {
    private fun ev(p: Float = 0f, h: Float = 0f, s: Float = 0f, g: Float = 0f, b: Float = 0f, ran: Boolean = true, avail: Boolean = true) =
        FrameEvidence(p, h, s, g, b, ran, avail)

    @Test fun ordinarySocialMediaContentIsNeverPositive() {
        val benign = listOf(
            ev(p = 0.05f, s = 0.85f),                  // swimsuit / gym / dance
            ev(p = 0.10f, s = 0.70f),                  // fashion
            ev(p = 0.15f, s = 0.40f),                  // kissing / romance
            ev(p = 0.70f, b = 0.80f),                  // beach nudity, no genitalia
            ev(p = 0.96f),                             // classifier alone, detector sees nothing
            ev(p = 0.10f, g = 0.70f),                  // anatomy / health: detector fires, classifier says neutral
            ev(p = 0.30f, ran = false),                // not even a candidate
            ev(h = 0.60f, g = 0.50f)                   // ordinary anime
        )
        for (e in benign) for (level in 0..2) assertFalse("level $level $e", ExplicitJudge.framePositive(e, level))
    }

    @Test fun explicitFramesNeedTwoModelsToAgree() {
        assertTrue(ExplicitJudge.framePositive(ev(p = 0.90f, g = 0.60f), 1))
        assertFalse(ExplicitJudge.framePositive(ev(p = 0.85f, g = 0.45f), 0))
        assertTrue(ExplicitJudge.framePositive(ev(p = 0.98f, b = 0.5f), 1))
        assertFalse(ExplicitJudge.framePositive(ev(p = 0.90f, avail = false), 1))     // detector missing -> much higher bar
        assertTrue(ExplicitJudge.framePositive(ev(p = 0.97f, avail = false), 1))
    }

    private fun feed(level: Int, vararg r: Boolean, step: Long = 1000L): Boolean {
        val w = ExplicitJudge.SustainWindow(); var t = 0L; var last = false
        for (x in r) { last = w.add(t, x, level); t += step }
        return last
    }

    @Test fun oneFrameNeverBlocksAndEvidenceMustBeSustained() {
        for (level in 0..2) assertFalse(feed(level, true))
        assertTrue(feed(1, true, true, false, true))
        assertFalse(feed(1, true, false, true, false))
        assertTrue(feed(2, true, false, true))
        assertFalse(feed(0, true, true, true, false))
        assertTrue(feed(0, true, true, true, true))
        assertFalse(feed(1, true, true, true, step = 0L))       // duplicate instant frames can't fake a span
    }

    @Test fun escalationStepsUp() {
        val e = Escalation()
        assertEquals(1, e.next("com.twitter.android", 0))
        assertEquals(2, e.next("com.twitter.android", 1000))
        assertEquals(3, e.next("com.twitter.android", 2000))
        assertEquals(1, e.next("com.twitter.android", 500_000))
    }

    @Test fun braveIsDetectedByFamilyNotOneExactPackage() {
        for (p in listOf("com.brave.browser", "com.brave.browser_beta", "com.brave.browser_nightly")) {
            assertTrue(BrowserSupport.isBrave(p))
            assertEquals(listOf("$p:id/url_bar"), BrowserSupport.urlViewIds(p))
        }
        assertFalse(BrowserSupport.isBrave("com.android.chrome"))
        assertNotNull(BrowserSupport.urlViewIds("com.android.chrome"))        // Chrome filtering is retained
        assertNull(BrowserSupport.urlViewIds("com.example.unknownbrowser"))
    }

    @Test fun feedAppsGetFasterSampling() {
        for (p in listOf("com.twitter.android", "com.zhiliaoapp.musically", "com.instagram.android")) assertTrue(SocialApps.isFeedApp(p))
        assertFalse(SocialApps.isFeedApp("com.brave.browser"))
        assertTrue(SocialApps.scanIntervalMs("com.twitter.android") < SocialApps.scanIntervalMs("com.brave.browser"))
    }

    @Test fun heuristicsCatchMirrorsAndSpareOrdinarySites() {
        for (d in listOf("xhamster45.desi", "xvideos-cdn.com", "pornhub.org", "new-xnxx-mirror.net", "tube8.fr")) assertNotNull(d, Suspicion.adultReason(d))
        for (d in listOf("wikipedia.org", "github.com", "essex.ac.uk", "brave.com", "x.com", "tiktok.com", "instagram.com")) assertNull(d, Suspicion.adultReason(d))
    }

    @Test fun nudeNetDecoderMatchesPythonReferenceOnRealModelOutput() {
        val raw = javaClass.classLoader!!.getResourceAsStream("nudenet_benign_output.bin")!!.readBytes()
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val out = Array(22) { FloatArray(2100) }
        for (r in 0 until 22) for (c in 0 until 2100) out[r][c] = bb.getFloat()
        val dets = NudeNetDecoder.decode(out, 0.20f)
        assertEquals(9, dets.size)                                           // same count as onnxruntime + numpy
        assertEquals(1, dets.maxByOrNull { it.score }!!.classId)             // FACE_FEMALE on a benign portrait
        assertEquals(0f, NudeNetDecoder.genitalScore(dets), 0f)
    }
}
