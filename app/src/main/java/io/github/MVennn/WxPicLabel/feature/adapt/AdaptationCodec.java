package io.github.MVennn.WxPicLabel.feature.adapt;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 自动适配状态在「微信进程 → 设置页」之间的纯文本编码。
 *
 * <p>不用 JSON / org.json：这个类只做 Map 级别的 key=value 文本，普通 JVM 单测可直接跑，
 * 传输层（FriendBridgeProvider）只负责按块拼接文本。
 */
public final class AdaptationCodec {

    public static final String FORMAT = "wxp-adaptation-1";

    public static final String SOURCE_KNOWN = "known";
    public static final String SOURCE_CACHE = "cache";
    public static final String SOURCE_SCAN = "scan";
    public static final String SOURCE_FAILED = "failed";

    private AdaptationCodec() {
    }

    public static final class Snapshot {
        public String hostVersion = "";
        public String versionCode = "";
        /** lastUpdateTime:apkLength，用于识别宿主 APK 是否变过。 */
        public String apkStamp = "";
        public String detectedAt = "";
        public String source = "";
        public DexDiscovery.Report report = new DexDiscovery.Report();

        public boolean complete() {
            return report.complete();
        }

        @Override
        public String toString() {
            return "Snapshot{host=" + hostVersion + "/" + versionCode + " stamp=" + apkStamp
                    + " at=" + detectedAt + " source=" + source + " " + report + "}";
        }
    }

    public static String encode(Snapshot s) {
        DexDiscovery.Report r = s.report == null ? new DexDiscovery.Report() : s.report;
        StringBuilder sb = new StringBuilder();
        line(sb, "format", FORMAT);
        line(sb, "host_version", s.hostVersion);
        line(sb, "host_version_code", s.versionCode);
        line(sb, "apk_stamp", s.apkStamp);
        line(sb, "detected_at", s.detectedAt);
        line(sb, "source", s.source);
        line(sb, "r_takeover_class", r.takeoverClass);
        line(sb, "r_takeover_method", r.takeoverMethod);
        line(sb, "r_params_class", r.paramsClass);
        line(sb, "r_batch_class", r.batchClass);
        line(sb, "r_batch_method", r.batchMethod);
        line(sb, "r_sent_class", r.sentClass);
        line(sb, "r_sent_method", r.sentMethod);
        line(sb, "r_message_class", r.messageClass);
        line(sb, "r_locator_class", r.locatorClass);
        line(sb, "r_locator_method", r.locatorMethod);
        line(sb, "r_problem", r.problem);
        return sb.toString();
    }

    public static Snapshot decode(String text) {
        Snapshot s = new Snapshot();
        if (text == null || text.isEmpty()) {
            return s;
        }
        Map<String, String> map = new LinkedHashMap<>();
        String[] lines = text.split("\n", -1);
        for (String line : lines) {
            String ln = line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
            int p = ln.indexOf('=');
            if (p <= 0) {
                continue;
            }
            map.put(ln.substring(0, p), ln.substring(p + 1));
        }
        if (!FORMAT.equals(map.get("format"))) {
            s.report.problem = "适配报告格式不兼容";
            return s;
        }
        s.hostVersion = get(map, "host_version");
        s.versionCode = get(map, "host_version_code");
        s.apkStamp = get(map, "apk_stamp");
        s.detectedAt = get(map, "detected_at");
        s.source = get(map, "source");
        DexDiscovery.Report r = s.report;
        r.takeoverClass = get(map, "r_takeover_class");
        r.takeoverMethod = get(map, "r_takeover_method");
        r.paramsClass = get(map, "r_params_class");
        r.batchClass = get(map, "r_batch_class");
        r.batchMethod = get(map, "r_batch_method");
        r.sentClass = get(map, "r_sent_class");
        r.sentMethod = get(map, "r_sent_method");
        r.messageClass = get(map, "r_message_class");
        r.locatorClass = get(map, "r_locator_class");
        r.locatorMethod = get(map, "r_locator_method");
        r.problem = get(map, "r_problem");
        return s;
    }

    private static void line(StringBuilder sb, String key, String value) {
        sb.append(key).append('=')
                .append(value == null ? "" : value.replace('\n', ' ').replace('\r', ' '))
                .append('\n');
    }

    private static String get(Map<String, String> map, String key) {
        String v = map.get(key);
        return v == null ? "" : v;
    }
}
