package io.github.MVennn.WxPicLabel.feature.imglabel;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Pattern;

/** 导入归位时间的纯解析与分配；本地时区解释，格式 yyyy-MM-dd HH:mm[:ss]（也接受 T 分隔）。 */
public final class RecordImportTime {
    private static final Pattern SPACES = Pattern.compile("[\\s\\u3000]+");
    private static final Pattern RANGE_SEPARATOR = Pattern.compile("\\s*(?:~|～|至|到|—)\\s*");
    private static final String[] FORMATS = {
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm"
    };

    private RecordImportTime() {
    }

    public static final class Range {
        public final long startMs;
        public final long endMs;

        Range(long startMs, long endMs) {
            this.startMs = startMs;
            this.endMs = endMs;
        }
    }

    /** 空输入沿用当前时刻；格式不合法、非正时间或结束早于开始时返回 null。 */
    public static Range parse(String text, long nowMs) {
        String normalized = SPACES.matcher(text == null ? "" : text).replaceAll(" ").trim()
                .replace('\uff1a', ':');
        if (normalized.isEmpty()) return new Range(nowMs, nowMs);
        String[] parts = RANGE_SEPARATOR.split(normalized, -1);
        if (parts.length < 1 || parts.length > 2) return null;
        Long start = parsePoint(parts[0].trim());
        Long end = parts.length == 1 ? start : parsePoint(parts[1].trim());
        if (start == null || end == null || start <= 0 || end < start) return null;
        return new Range(start, end);
    }

    /** 闭区间等间隔分配：首条=start、末条=end；只有一条时取 start。 */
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

    /** 确认弹窗里显示给用户的最终归位口径。 */
    public static String describe(Range range) {
        if (range == null) return "";
        if (range.startMs == range.endMs) return format(range.startMs);
        return format(range.startMs) + " ~ " + format(range.endMs);
    }

    public static String format(long atMs) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new Date(atMs));
    }

    private static Long parsePoint(String value) {
        for (String pattern : FORMATS) {
            SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.ROOT);
            format.setLenient(false);
            ParsePosition pos = new ParsePosition(0);
            Date parsed = format.parse(value, pos);
            if (parsed != null && pos.getErrorIndex() < 0 && pos.getIndex() == value.length()) {
                return parsed.getTime();
            }
        }
        return null;
    }
}
