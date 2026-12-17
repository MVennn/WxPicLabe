package io.github.MVennn.WxPicLabel.feature.imglabel;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 发送记录复制文本的导入编解码。纯 Java，App 页面与微信进程共用同一套口径。 */
public final class RecordImport {
    private static final Pattern SUFFIX = Pattern.compile("^(.+) \\+(\\d+)$");
    private static final Pattern BATCH_ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");
    private static final String IMPORT_PREFIX = "i|";
    private static final String RANGE_PREFIX = "j|";

    /** 一次导入的条数上限，与发送台账的 MAX_EVENTS 留量一致，避免在界面上误点整页文本。 */
    public static final int MAX_LINES = 600;

    private RecordImport() {}

    public static final class Entry {
        public final String label;
        public final int n;

        public Entry(String label, int n) {
            this.label = label;
            this.n = n;
        }
    }

    public static final class Batch {
        public final String id;
        /** 入队（提交）时刻；旧 i| 动作同时把每个事件写在这个时刻。 */
        public final long at;
        public final List<Entry> entries;
        private final long[] times;

        Batch(String id, long at, List<Entry> entries) {
            this(id, at, entries, null);
        }

        Batch(String id, long at, List<Entry> entries, long[] times) {
            this.id = id;
            this.at = at;
            this.entries = entries;
            this.times = times;
        }

        /** 第 index 条事件最终落盘的发送时刻；旧导入没有独立时间数组时沿用提交时刻。 */
        public long timeAt(int index) {
            if (times == null) return at;
            return times[index];
        }
    }

    /** 两种导入动作共用批次幂等标记和 payload，调用方不需要猜测格式。 */
    public static boolean isImportOp(String op) {
        return op != null && (op.startsWith(IMPORT_PREFIX) || op.startsWith(RANGE_PREFIX));
    }

    /** 一行一条；只把复制功能会生成的规范 ` +N`（N >= 2）还原为追加次数。 */
    public static List<Entry> parseText(String text) {
        List<Entry> out = new ArrayList<>();
        if (text == null) return out;
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        for (String raw : normalized.split("\n", -1)) {
            String line = raw;
            if (line.isEmpty() || line.trim().isEmpty()) continue;
            out.add(parseLine(line));
        }
        return out;
    }

    private static Entry parseLine(String line) {
        Matcher m = SUFFIX.matcher(line);
        if (m.matches()) {
            String digits = m.group(2);
            try {
                int n = Integer.parseInt(digits);
                if (n >= 2 && Integer.toString(n).equals(digits)) {
                    return new Entry(m.group(1), n);
                }
            } catch (NumberFormatException ignored) {
                // 非规范数字按普通标签处理。
            }
        }
        return new Entry(line, 0);
    }

    /** 生成一条导入动作：i|批次ID|导入时间|URL 编码的(label,n)列表。 */
    public static String encodeOp(String id, long at, List<Entry> entries) {
        if (id == null || !BATCH_ID.matcher(id).matches() || at <= 0) return null;
        String payload = encodePayload(entries);
        if (payload == null) return null;
        return IMPORT_PREFIX + id + "|" + at + "|" + payload;
    }

    /**
     * 生成带自定义归位时间的导入动作：j|批次ID|提交时刻|起始时刻|结束时刻|URL 编码的(label,n)列表。
     * 提交时刻用于队列 token 去重，起止时刻只决定事件落盘时间，两者不可混用。
     */
    public static String encodeRangeOp(String id, long submittedAt, long startAt, long endAt,
                                       List<Entry> entries) {
        if (id == null || !BATCH_ID.matcher(id).matches() || submittedAt <= 0 || startAt <= 0
                || endAt < startAt) return null;
        String payload = encodePayload(entries);
        if (payload == null) return null;
        return RANGE_PREFIX + id + "|" + submittedAt + "|" + startAt + "|" + endAt + "|" + payload;
    }

    private static String encodePayload(List<Entry> entries) {
        if (entries == null || entries.isEmpty() || entries.size() > MAX_LINES) return null;
        StringBuilder payload = new StringBuilder();
        for (Entry entry : entries) {
            if (entry == null || entry.label == null || entry.label.isEmpty() || entry.n < 0) return null;
            if (payload.length() > 0) payload.append('&');
            try {
                payload.append(URLEncoder.encode(entry.label, "UTF-8"));
            } catch (UnsupportedEncodingException e) {
                throw new IllegalStateException(e);
            }
            payload.append('=').append(entry.n);
        }
        return payload.toString();
    }

    /** 解析 App 写入的导入动作；格式或内容不合法时返回 null，避免只导入半批。 */
    public static Batch parseOp(String op) {
        if (!isImportOp(op)) return null;
        if (op.startsWith(RANGE_PREFIX)) return parseRangeOp(op);
        String[] p = op.split("\\|", 4);
        if (p.length != 4 || !"i".equals(p[0]) || !BATCH_ID.matcher(p[1]).matches()) return null;
        long at;
        try {
            at = Long.parseLong(p[2]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (at <= 0 || p[3].isEmpty()) return null;
        List<Entry> entries = decodePayload(p[3]);
        return entries == null ? null : new Batch(p[1], at, entries);
    }

    private static Batch parseRangeOp(String op) {
        String[] p = op.split("\\|", 6);
        if (p.length != 6 || !"j".equals(p[0]) || !BATCH_ID.matcher(p[1]).matches() || p[5].isEmpty()) {
            return null;
        }
        long submittedAt;
        long startAt;
        long endAt;
        try {
            submittedAt = Long.parseLong(p[2]);
            startAt = Long.parseLong(p[3]);
            endAt = Long.parseLong(p[4]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (submittedAt <= 0 || startAt <= 0 || endAt < startAt) return null;
        List<Entry> entries = decodePayload(p[5]);
        if (entries == null) return null;
        long[] times = RecordImportTime.distribute(startAt, endAt, entries.size());
        return new Batch(p[1], submittedAt, entries, times);
    }

    private static List<Entry> decodePayload(String payload) {
        List<Entry> entries = new ArrayList<>();
        for (String pair : payload.split("&", -1)) {
            int eq = pair.indexOf('=');
            if (eq <= 0 || eq == pair.length() - 1) return null;
            String label;
            int n;
            try {
                label = URLDecoder.decode(pair.substring(0, eq), "UTF-8");
                String digits = pair.substring(eq + 1);
                n = Integer.parseInt(digits);
                if (!Integer.toString(n).equals(digits)) return null;
            } catch (IllegalArgumentException | UnsupportedEncodingException e) {
                return null;
            }
            if (label.isEmpty() || n < 0) return null;
            entries.add(new Entry(label, n));
        }
        if (entries.isEmpty() || entries.size() > MAX_LINES) return null;
        return entries;
    }
}
