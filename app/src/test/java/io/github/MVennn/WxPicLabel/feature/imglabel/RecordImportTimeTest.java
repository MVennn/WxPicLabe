package io.github.MVennn.WxPicLabel.feature.imglabel;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.time.LocalDateTime;
import java.time.ZoneId;

import org.junit.Test;

public class RecordImportTimeTest {
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    @Test
    public void wheelFieldsConvertToLocalEpochMillis() {
        long actual = RecordImportTime.toEpochMillis(2025, 12, 17, 9, 5, SHANGHAI);
        long expected = LocalDateTime.of(2025, 12, 17, 9, 5).atZone(SHANGHAI).toInstant().toEpochMilli();
        assertEquals(expected, actual);
    }

    @Test
    public void epochMillisRestoreSameLocalFieldsAcrossZoneAndRounding() {
        long atMs = LocalDateTime.of(2026, 2, 28, 23, 59, 42, 123_000_000).atZone(SHANGHAI).toInstant().toEpochMilli();
        LocalDateTime restored = RecordImportTime.fromEpochMillis(atMs, SHANGHAI);
        assertEquals(LocalDateTime.of(2026, 2, 28, 23, 59, 42, 123_000_000), restored);
        assertEquals(LocalDateTime.of(2026, 2, 28, 23, 59), RecordImportTime.fromEpochMillis(RecordImportTime.floorToMinute(atMs, SHANGHAI), SHANGHAI));
    }

    @Test
    public void monthDayLimitTracksLeapYearAndMonthChange() {
        assertEquals(29, RecordImportTime.daysInMonth(2024, 2));
        assertEquals(28, RecordImportTime.daysInMonth(2025, 2));
        assertEquals(30, RecordImportTime.daysInMonth(2026, 4));
    }

    @Test
    public void singlePickedTimeFormatShowsLocalMinutePrecision() {
        long picked = RecordImportTime.toEpochMillis(2025, 12, 1, 9, 0, SHANGHAI);
        assertEquals("2025-12-01 09:00", RecordImportTime.format(picked, SHANGHAI));
    }

    @Test
    public void distributionKeepsClosedEndpointsAndDegeneratesToSinglePoint() {
        assertArrayEquals(new long[]{0, 3, 6, 10}, RecordImportTime.distribute(0, 10, 4));
        assertArrayEquals(new long[]{1_000, 4_000, 7_000, 10_000}, RecordImportTime.distribute(1_000, 10_000, 4));
        assertArrayEquals(new long[]{1_000, 1_000, 1_000}, RecordImportTime.distribute(1_000, 1_000, 3));
        assertArrayEquals(new long[]{1_000}, RecordImportTime.distribute(1_000, 10_000, 1));
    }
}
