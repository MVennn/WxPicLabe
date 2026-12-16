package io.github.MVennn.WxPicLabel.feature.adapt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 自动适配快照的传输编码：缺字段、坏格式、未完成判定的回归钉。 */
class AdaptationCodecTest {

    @Test
    fun roundTripKeepsHostAndPartialMapping() {
        val snap = AdaptationCodec.Snapshot().apply {
            hostVersion = "8.0.82"
            versionCode = "3250"
            apkStamp = "1700000000000:123456789"
            detectedAt = "2026-12-16 10:30:00"
            source = AdaptationCodec.SOURCE_SCAN
            report.batchClass = "ab.cd"
            report.batchMethod = "ef"
            report.paramsClass = "gh.k"
            report.problem = "接管入口：无匹配候选"
        }
        val text = AdaptationCodec.encode(snap)
        val back = AdaptationCodec.decode(text)
        assertEquals("format=" + AdaptationCodec.FORMAT, text.lineSequence().first())
        assertEquals("8.0.82", back.hostVersion)
        assertEquals("3250", back.versionCode)
        assertEquals(snap.apkStamp, back.apkStamp)
        assertEquals(AdaptationCodec.SOURCE_SCAN, back.source)
        assertEquals("ab.cd", back.report.batchClass)
        assertEquals("gh.k", back.report.paramsClass)
        assertTrue(back.report.hasBatch())
        assertFalse(back.complete())
        assertEquals("接管入口：无匹配候选", back.report.problem)
    }

    @Test
    fun completeRequiresAllFourRoles() {
        val r = DexDiscovery.Report()
        r.takeoverClass = "t"; r.takeoverMethod = "a"; r.paramsClass = "p"
        r.batchClass = "b"; r.batchMethod = "v"
        r.sentClass = "s"; r.sentMethod = "f"; r.messageClass = "m"
        r.locatorClass = "l"; r.locatorMethod = "c"
        assertTrue(r.complete())
        r.locatorMethod = ""
        assertFalse(r.complete())
        assertFalse(r.hasLocator())
        assertTrue(r.hasTakeover())
        assertTrue(r.hasBatch())
        assertTrue(r.hasSent())
    }

    @Test
    fun emptyOrForeignFormatDoesNotPretendToBeAdapted() {
        val empty = AdaptationCodec.decode("")
        assertEquals("", empty.source)
        assertEquals("", empty.versionCode)
        assertFalse(empty.complete())

        val old = AdaptationCodec.decode("format=other" + "\n" + "host_version=8.0.81")
        assertTrue(old.source.isEmpty())
        assertFalse(old.complete())
        assertEquals("适配报告格式不兼容", old.report.problem)
    }

    @Test
    fun newlinesInProblemAreFlattenedSoChunkTextStaysLineBased() {
        val snap = AdaptationCodec.Snapshot()
        snap.source = AdaptationCodec.SOURCE_SCAN
        snap.report.problem = "line1\nline2"
        val back = AdaptationCodec.decode(AdaptationCodec.encode(snap))
        assertEquals("line1 line2", back.report.problem)
    }

    @Test
    fun missingApkPathYieldsExplicitProblemInsteadOfCrashing() {
        val r = DexDiscovery.discoverFromApks(arrayOf("Z:/definitely/not/here.apk"), null)
        assertFalse(r.complete())
        assertTrue(r.problem.contains("批次入口"))
        assertTrue(r.problem.contains("人工") || r.problem.contains("未定位") || r.problem.contains("无匹配"))
    }
}
