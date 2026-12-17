package io.github.MVennn.WxPicLabel.app

import io.github.MVennn.WxPicLabel.feature.imglabel.RecordImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordImportPreviewTest {
    private fun op(id: String, at: Long, vararg entries: Pair<String, Int>): String =
        RecordImport.encodeOp(id, at, entries.map { RecordImport.Entry(it.first, it.second) })

    @Test
    fun noPreviewBeforeAnyQueuedEditOrAfterItWasApplied() {
        val ops = setOf(op("first", 100L, "甲" to 2))
        assertTrue(RecordImportPreview.merge(emptyList(), ops, "", "").isEmpty())
        assertTrue(RecordImportPreview.merge(emptyList(), ops, "token-2", "token-2").isEmpty())
    }

    @Test
    fun historicalRangeUsesSubmissionTokenWindowAndKeepsPerRowTimes() {
        val entries = RecordImport.parseText("旧甲 +2\n旧乙 +3\n旧丙")
        val ranged = RecordImport.encodeRangeOp("old", 1_500L, 100L, 300L, entries)
        val ops = setOf(ranged)

        val events = RecordImportPreview.merge(emptyList(), ops, "1600", "1000")

        assertEquals(listOf("旧甲", "旧乙", "旧丙"), events.map { it.label })
        assertEquals(listOf(2, 3, 0), events.map { it.n })
        assertEquals(listOf(100L, 200L, 300L), events.map { it.at })
        assertEquals(listOf("iold", "iold", "iold"), events.map { it.batch })
        assertTrue(RecordImportPreview.merge(emptyList(), ops, "1400", "1500").isEmpty())

        val delivered = events.mapIndexed { index, ev -> ev.copy(seq = index + 8L) }
        assertEquals(delivered, RecordImportPreview.merge(delivered, ops, "1600", "1000"))
    }

    @Test
    fun pendingBatchIsOneReadonlyEventPerLine() {
        val ops = setOf(op("first", 100L, "甲" to 2, "乙" to 0))

        val events = RecordImportPreview.merge(emptyList(), ops, "token-2", "token-1")

        assertEquals(listOf("甲", "乙"), events.map { it.label })
        assertEquals(listOf(2, 0), events.map { it.n })
        assertEquals(listOf(100L, 100L), events.map { it.at })
        assertEquals(listOf("ifirst", "ifirst"), events.map { it.batch })
        assertEquals(listOf(0L, 0L), events.map { it.seq })
    }

    @Test
    fun batchAlreadyDeliveredBySnapshotIsNotDuplicated() {
        val ops = setOf(op("first", 100L, "甲" to 2), op("second", 200L, "乙" to 0))
        val delivered = listOf(RecordStore.Event(7L, 100L, "甲", 2, "ifirst"))

        val events = RecordImportPreview.merge(delivered, ops, "token-2", "token-1")

        assertEquals(delivered + listOf(RecordStore.Event(0L, 200L, "乙", 0, "isecond")), events)
    }

    @Test
    fun multiplePendingBatchesKeepTheirTimeAndLineOrder() {
        val ops = setOf(
            op("second", 200L, "后一" to 0),
            op("first", 100L, "前一" to 0, "前二" to 3),
        )

        val events = RecordImportPreview.merge(emptyList(), ops, "token-2", "token-1")

        assertEquals(listOf("前一", "前二", "后一"), events.map { it.label })
        assertEquals(listOf("ifirst", "ifirst", "isecond"), events.map { it.batch })
    }

    @Test
    fun invalidImportOpIsIgnoredWhileOtherPendingBatchStillShows() {
        val ops = setOf("i|broken", "not-an-import", op("ok", 100L, "甲" to 0))

        val events = RecordImportPreview.merge(emptyList(), ops, "token-2", "token-1")

        assertEquals(listOf("甲"), events.map { it.label })
    }
    @Test
    fun oldImportThatWasAppliedThenDeletedIsNotResurrectedByANewerPendingEdit() {
        val ops = setOf(op("first", 1_000L, "甲" to 2), "d|99")

        // 快照已确认到 1000；后来普通动作又写到 2000，但 1000 的导入批次已处理且被删。
        assertTrue(RecordImportPreview.merge(emptyList(), ops, "2000", "1000").isEmpty())
    }

    @Test
    fun importSubmittedAfterTheAppliedTokenStillPreviews() {
        val ops = setOf(op("first", 1_500L, "甲" to 2))

        val events = RecordImportPreview.merge(emptyList(), ops, "1500", "1000")

        assertEquals(listOf("甲"), events.map { it.label })
    }

}
