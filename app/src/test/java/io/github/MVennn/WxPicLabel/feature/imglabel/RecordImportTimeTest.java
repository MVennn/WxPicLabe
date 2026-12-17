package io.github.MVennn.WxPicLabel.feature.imglabel;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Calendar;

/** 归位时间输入是纯本地解析：不依赖 Android，也不读取当前系统时间用于非空输入。 */
public class RecordImportTimeTest {
    @Test
    public void blankUsesNow() {
        RecordImportTime.Range range = RecordImportTime.parse(" \t\n\u3000 ", 123456789L);
        assertNotNull(range);
        assertEquals(123456789L, range.startMs);
        assertEquals(123456789L, range.endMs);
        RecordImportTime.Range empty = RecordImportTime.parse(null, 999L);
        assertEquals(999L, empty.startMs);
        assertEquals(999L, empty.endMs);
    }

    @Test
    public void singlePointUsesLocalTimeAndAcceptsOptionalSeconds() {
        RecordImportTime.Range range = RecordImportTime.parse("2025-11-03 08:05", 0L);
        assertNotNull(range);
        assertEquals(local(2025, 11, 3, 8, 5, 0), range.startMs);
        assertEquals(range.startMs, range.endMs);
        RecordImportTime.Range withSeconds = RecordImportTime.parse("2025-11-03T08:05:09", 0L);
        assertEquals(local(2025, 11, 3, 8, 5, 9), withSeconds.startMs);
        assertEquals(withSeconds.startMs, withSeconds.endMs);
    }

    @Test
    public void rangeAcceptsPlacementSeparatorsAndFullWidthColon() {
        RecordImportTime.Range range = RecordImportTime.parse(
                " 2025-11-03 08：05 ～ 2025-11-04 18:30 ", 0L);
        assertNotNull(range);
        assertEquals(local(2025, 11, 3, 8, 5, 0), range.startMs);
        assertEquals(local(2025, 11, 4, 18, 30, 0), range.endMs);
        RecordImportTime.Range viaTo = RecordImportTime.parse(
                "2025-11-03T08:05:09 至 2025-11-03 18:30:00", 0L);
        assertNotNull(viaTo);
        assertEquals(local(2025, 11, 3, 8, 5, 9), viaTo.startMs);
        assertEquals(local(2025, 11, 3, 18, 30, 0), viaTo.endMs);
        assertNotNull(RecordImportTime.parse("2025-11-03 08:05到2025-11-03 18:30", 0L));
    }

    @Test
    public void rejectsInvalidOrReversedTimes() {
        String[] bad = {
                "2025-11-03",
                "2025-02-30 09:00",
                "2025-11-03 24:00",
                "2025-11-03 08:05 trailing",
                "2025-11-03 08:05 ~ 2025-11-03 08:04",
                "2025-11-03 08:05 ~ ",
                "~ 2025-11-03 08:05",
                "2025-11-03 08:05 ~ 2025-11-03 18:30 ~ 2025-11-03 19:00",
                "not-a-time"
        };
        for (String text : bad) assertNull(text, RecordImportTime.parse(text, 0L));
    }

    @Test
    public void distributesInclusivelyInListedOrder() {
        assertArrayEquals(new long[]{100L, 250L, 400L}, RecordImportTime.distribute(100L, 400L, 3));
        assertArrayEquals(new long[]{100L, 103L, 106L, 110L}, RecordImportTime.distribute(100L, 110L, 4));
        assertArrayEquals(new long[]{100L}, RecordImportTime.distribute(100L, 400L, 1));
        assertArrayEquals(new long[]{100L, 100L}, RecordImportTime.distribute(100L, 100L, 2));
        assertEquals(0, RecordImportTime.distribute(100L, 400L, 0).length);
    }

    @Test
    public void describesSinglePointAndClosedRange() {
        long start = local(2025, 11, 3, 8, 5, 0);
        long end = local(2025, 11, 4, 18, 30, 0);
        assertEquals("2025-11-03 08:05", RecordImportTime.format(start));
        assertEquals("2025-11-03 08:05 ~ 2025-11-04 18:30",
                RecordImportTime.describe(new RecordImportTime.Range(start, end)));
        assertEquals("2025-11-03 08:05", RecordImportTime.describe(new RecordImportTime.Range(start, start)));
    }

    private static long local(int year, int month, int day, int hour, int minute, int second) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.setLenient(false);
        calendar.set(year, month - 1, day, hour, minute, second);
        return calendar.getTimeInMillis();
    }
}
