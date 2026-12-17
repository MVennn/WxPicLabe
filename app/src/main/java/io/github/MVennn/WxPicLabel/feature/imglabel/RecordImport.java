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
        public final long at;
        public final List<Entry> entries;

        Batch(String id, long at, List<Entry> entries) {
            this.id = id;
            this.at = at;
            this.entries = entries;
        }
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
        if (id == null || !BATCH_ID.matcher(id).matches() || at <= 0 || entries == null
                || entries.isEmpty() || entries.size() > MAX_LINES) return null;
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
        return "i|" + id + "|" + at + "|" + payload;
    }

    /** 解析 App 写入的导入动作；格式或内容不合法时返回 null，避免只导入半批。 */
    public static Batch parseOp(String op) {
        if (op == null) return null;
        String[] p = op.split("\\|", 4);
        if (p.length != 4 || !"i".equals(p[0]) || !BATCH_ID.matcher(p[1]).matches()) return null;
        long at;
        try {
            at = Long.parseLong(p[2]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (at <= 0 || p[3].isEmpty()) return null;
        List<Entry> entries = new ArrayList<>();
        for (String pair : p[3].split("&", -1)) {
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
        return new Batch(p[1], at, entries);
    }
}
