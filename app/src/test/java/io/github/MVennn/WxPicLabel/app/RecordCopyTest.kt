package io.github.MVennn.WxPicLabel.app

import io.github.MVennn.WxPicLabel.feature.imglabel.RepeatWindow
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class RecordCopyTest {

    /** 本地时区的某天某时某分；RepeatWindow 同样按本地时区判定。 */
    private fun at(hour: Int, minute: Int): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, hour)
        c.set(Calendar.MINUTE, minute)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun ev(label: String, n: Int, at: Long, seq: Long = 1L) =
        RecordStore.Event(seq = seq, at = at, label = label, n = n, batch = "b")

    @Test
    fun repeatOffNeverAppends() {
        val events = listOf(ev("猫", 1, at(10, 0)), ev("猫", 2, at(10, 1)), ev("猫", 3, at(10, 2)))
        assertEquals("猫\n猫\n猫", RecordCopy.text(events, repeatOn = false, window = RepeatWindow.ALL_DAY))
    }

    @Test
    fun repeatOnAppendsStoredCountFromSecondOnward() {
        val events = listOf(ev("猫", 0, at(10, 0)), ev("猫", 1, at(10, 1)), ev("猫", 2, at(10, 2)), ev("猫", 3, at(10, 3)))
        assertEquals("猫\n猫\n猫 +2\n猫 +3", RecordCopy.text(events, repeatOn = true, window = RepeatWindow.ALL_DAY))
    }

    @Test
    fun windowOnlyAppendsForEventsInsideIt() {
        val window = RepeatWindow.parse("09:00-12:00")
        val events = listOf(
            ev("早", 2, at(8, 59)),
            ev("起", 3, at(9, 0)),
            ev("中", 4, at(11, 59)),
            ev("止", 5, at(12, 0)),
        )
        assertEquals("早\n起 +3\n中 +4\n止", RecordCopy.text(events, repeatOn = true, window = window))
    }

    @Test
    fun oneLinePerRenameIncludingLegacyAndEmptyGroup() {
        val events = listOf(ev("旧记录", 2, at(10, 0), seq = 0L), ev("新记录", 3, at(10, 1)))
        assertEquals("旧记录 +2\n新记录 +3", RecordCopy.text(events, repeatOn = true, window = RepeatWindow.ALL_DAY))
        assertEquals("", RecordCopy.text(emptyList(), repeatOn = true, window = RepeatWindow.ALL_DAY))
    }
}
