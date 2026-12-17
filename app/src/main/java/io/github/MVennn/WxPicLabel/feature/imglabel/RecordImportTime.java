package io.github.MVennn.WxPicLabel.feature.imglabel;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** 导入归位时间的纯转换与分配；日期时刻由本地滚轮逐列选择，不再解析手输文本。 */
public final class RecordImportTime {
    private RecordImportTime() {
    }


    /** 滚轮选出的本地日期时刻（秒为 0）转 epoch 毫秒。 */
    public static long toEpochMillis(int year, int month, int day, int hour, int minute) {
        return toEpochMillis(year, month, day, hour, minute, ZoneId.systemDefault());
    }

    static long toEpochMillis(int year, int month, int day, int hour, int minute, ZoneId zone) {
        return LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli();
    }

    /** epoch 毫秒还原成本地日期时刻，供滚轮初始化与回读。 */
    public static LocalDateTime fromEpochMillis(long atMs) {
        return fromEpochMillis(atMs, ZoneId.systemDefault());
    }

    static LocalDateTime fromEpochMillis(long atMs, ZoneId zone) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(atMs), zone);
    }

    /** 当前时刻向下取整到分钟，作为滚轮默认值；不改变时区。 */
    public static long floorToMinute(long atMs) {
        return floorToMinute(atMs, ZoneId.systemDefault());
    }

    static long floorToMinute(long atMs, ZoneId zone) {
        return Instant.ofEpochMilli(atMs).atZone(zone).truncatedTo(ChronoUnit.MINUTES).toInstant().toEpochMilli();
    }

    /** 指定年月实际天数，供日滚轮上限与换月时夹取。 */
    public static int daysInMonth(int year, int month) {
        return YearMonth.of(year, month).lengthOfMonth();
    }


    /** 闭区间等间隔分配：首条=start、末条=end；只有一条或起止相同时全部取 start。 */
    public static long[] distribute(long startMs, long endMs, int count) {
        if (count <= 0) return new long[0];
        long[] result = new long[count];
        result[0] = startMs;
        if (count == 1 || endMs <= startMs) {
            for (int i = 1; i < count; i++) result[i] = startMs;
            return result;
        }
        long gaps = count - 1;
        long span = endMs - startMs;
        long step = span / gaps;
        long remainder = span % gaps;
        for (int i = 0; i < count; i++) {
            result[i] = startMs + step * i + (remainder * i) / gaps;
        }
        return result;
    }

    /** 确认弹窗显示与回读用的本地日期时刻文案，精确到分钟。 */
    public static String format(long atMs) {
        return format(atMs, ZoneId.systemDefault());
    }


    static String format(long atMs, ZoneId zone) {
        LocalDateTime time = fromEpochMillis(atMs, zone);
        return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d %02d:%02d",
                time.getYear(), time.getMonthValue(), time.getDayOfMonth(), time.getHour(), time.getMinute());
    }
}
