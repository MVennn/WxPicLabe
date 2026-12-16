package io.github.MVennn.WxPicLabel.feature.adapt;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 宿主升级重混淆后的发送链自动定位器。
 *
 * <p>只依赖标准 JDK（不引用 Android / Xposed 类），因此既能跑在微信进程里，
 * 也能在普通 JVM 里对真实 APK 做离线验证。扫描时逐个 dex 读取、扫描完立刻释放，
 * 不会把整份 APK 的所有 dex 同时留在内存里。
 *
 * <p>定位依据不是旧混淆名，而是重混淆后仍保留的宿主语义锚点：
 * <ul>
 *   <li>批次入口：旧缩略图刷新日志常量 + 单参返回 ArrayList；</li>
 *   <li>发送成功信号：album_media_send_succ + (owner, storage 消息类) -> void；</li>
 *   <li>服务定位器：calling getService(...) + static (Class) -> service；</li>
 *   <li>接管入口：ImgSendLogic 锚点 + 具有 Activity/两个 HashMap 字段的启动类，
 *       参数中同时出现 Runnable 与批次入口的 DTO。</li>
 * </ul>
 * 找不到、多个同分候选或参数结构对不上时返回空字段与中文原因，由调用方显式降级，
 * 绝不猜测使用第一个候选。
 */
public final class DexDiscovery {

    public interface Logger {
        void log(String message);
    }

    private static final Logger SILENT = new Logger() {
        @Override
        public void log(String message) {
            // no-op
        }
    };

    // 常量字符串锚点：在 8.0.81 的重混淆后仍然保留。
    private static final String A_LEGACY = "legacy_image_preparation_finished";
    private static final String A_REFRESH = "cannot refresh legacy sending thumbnail";
    private static final String A_SUCCESS = "album_media_send_succ";
    private static final String A_LOCATOR = "calling getService(...)";
    private static final String A_IMG = "MicroMsg.ImgSendLogic";

    private static final int BIT_BATCH_A = 1;
    private static final int BIT_BATCH_B = 2;
    private static final int BIT_SUCCESS = 4;
    private static final int BIT_LOCATOR = 8;
    private static final int BIT_IMG = 16;
    private static final int BIT_BATCH = BIT_BATCH_A | BIT_BATCH_B;

    private static final String APP_COMPAT = "Landroidx/appcompat/app/AppCompatActivity;";
    private static final String HASH_MAP = "Ljava/util/HashMap;";
    private static final String RUNNABLE = "Ljava/lang/Runnable;";

    private static final String[] ANCHOR_STRINGS = {
            A_LEGACY, A_REFRESH, A_SUCCESS, A_LOCATOR, A_IMG
    };
    private static final int[] ANCHOR_BITS = {
            BIT_BATCH_A, BIT_BATCH_B, BIT_SUCCESS, BIT_LOCATOR, BIT_IMG
    };
    private static final byte[][] ANCHOR_BYTES = new byte[ANCHOR_STRINGS.length][];

    static {
        for (int i = 0; i < ANCHOR_STRINGS.length; i++) {
            ANCHOR_BYTES[i] = ANCHOR_STRINGS[i].getBytes(StandardCharsets.UTF_8);
        }
    }

    private DexDiscovery() {
    }

    /** 一次自动定位的产出；空串表示该角色未定位。 */
    public static final class Report {
        public String takeoverClass = "";
        public String takeoverMethod = "";
        public String paramsClass = "";
        public String batchClass = "";
        public String batchMethod = "";
        public String sentClass = "";
        public String sentMethod = "";
        public String messageClass = "";
        public String locatorClass = "";
        public String locatorMethod = "";
        /** 未完成项与原因，多条用「；」连接；全部成功时为空串。 */
        public String problem = "";

        public boolean complete() {
            return !takeoverClass.isEmpty() && !takeoverMethod.isEmpty()
                    && !paramsClass.isEmpty()
                    && !batchClass.isEmpty() && !batchMethod.isEmpty()
                    && !sentClass.isEmpty() && !sentMethod.isEmpty() && !messageClass.isEmpty()
                    && !locatorClass.isEmpty() && !locatorMethod.isEmpty();
        }

        public boolean hasTakeover() {
            return !takeoverClass.isEmpty() && !takeoverMethod.isEmpty() && !paramsClass.isEmpty();
        }

        public boolean hasBatch() {
            return !batchClass.isEmpty() && !batchMethod.isEmpty() && !paramsClass.isEmpty();
        }

        public boolean hasSent() {
            return !sentClass.isEmpty() && !sentMethod.isEmpty() && !messageClass.isEmpty();
        }

        public boolean hasLocator() {
            return !locatorClass.isEmpty() && !locatorMethod.isEmpty();
        }

        @Override
        public String toString() {
            return "Report{takeover=" + takeoverClass + "#" + takeoverMethod
                    + " params=" + paramsClass
                    + " batch=" + batchClass + "#" + batchMethod
                    + " sent=" + sentClass + "#" + sentMethod + " msg=" + messageClass
                    + " locator=" + locatorClass + "#" + locatorMethod
                    + " complete=" + complete() + " problem={" + problem + "}}";
        }
    }

    /** 扫描若干 APK（base / split）里全部 classes*.dex。 */
    public static Report discoverFromApks(String[] apkPaths, Logger logger) {
        Logger log = logger == null ? SILENT : logger;
        Findings f = new Findings();
        if (apkPaths == null || apkPaths.length == 0) {
            Report r = new Report();
            r.problem = "没有可扫描的 APK 路径";
            return r;
        }
        Set<String> seenDex = new HashSet<>();
        long started = System.currentTimeMillis();
        int dexCount = 0;
        for (String apkPath : apkPaths) {
            if (apkPath == null || apkPath.isEmpty()) {
                continue;
            }
            File file = new File(apkPath);
            if (!file.isFile()) {
                log.log("adapt-scan: apk missing: " + apkPath);
                continue;
            }
            ZipFile zip = null;
            try {
                zip = new ZipFile(file);
                Enumeration<? extends ZipEntry> en = zip.entries();
                while (en.hasMoreElements()) {
                    ZipEntry entry = en.nextElement();
                    String name = entry.getName();
                    if (entry.isDirectory() || !name.startsWith("classes") || !name.endsWith(".dex")) {
                        continue;
                    }
                    String key = file.getCanonicalPath() + "!" + name;
                    if (!seenDex.add(key)) {
                        continue;
                    }
                    long t0 = System.currentTimeMillis();
                    byte[] data = readAll(zip, entry);
                    if (data == null || data.length < 0x70) {
                        continue;
                    }
                    DexImage dex = new DexImage(data, name, log);
                    dex.scan(f, log);
                    dexCount++;
                    log.log("adapt-scan: " + name + " " + data.length + " bytes in "
                            + (System.currentTimeMillis() - t0) + "ms, rawHits=" + f.rawHits
                            + ", shapes=" + f.shapes.size());
                }
            } catch (Throwable t) {
                log.log("adapt-scan: open failed " + apkPath + ": " + t);
            } finally {
                if (zip != null) {
                    try {
                        zip.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        log.log("adapt-scan: scanned " + dexCount + " dex in "
                + (System.currentTimeMillis() - started) + "ms, rawHits=" + f.rawHits
                + ", shapeCandidates=" + f.shapes.size());
        return f.select(log);
    }

    private static byte[] readAll(ZipFile zip, ZipEntry entry) throws IOException {
        InputStream in = zip.getInputStream(entry);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(4096, (int) Math.min(entry.getSize(), 8 * 1024 * 1024L)));
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    /** 跨 dex 累积的扫描结果。 */
    private static final class Findings {
        final List<Hit> hits = new ArrayList<>();
        final List<ShapeClass> shapes = new ArrayList<>();
        int rawHits;

        Report select(Logger log) {
            Report r = new Report();
            List<String> problems = new ArrayList<>();

            Hit batch = null;
            int batchCount = 0;
            for (Hit h : hits) {
                if ((h.mask & BIT_BATCH) == 0) {
                    continue;
                }
                if (h.params.length == 1 && isListReturn(h.ret)) {
                    batchCount++;
                    batch = h;
                }
            }
            if (batchCount == 1) {
                r.batchClass = className(batch.owner);
                r.batchMethod = batch.name;
                r.paramsClass = className(batch.params[0]);
            } else {
                problems.add("批次入口：" + (batchCount == 0 ? "无匹配候选" : "候选不唯一(" + batchCount + ")"));
            }

            if (!r.paramsClass.isEmpty()) {
                ShapeClass best = null;
                int bestScore = Integer.MIN_VALUE;
                int bestCount = 0;
                String bestSig = "";
                String dtoDesc = descriptor(r.paramsClass);
                for (ShapeClass shape : shapes) {
                    for (CandMethod m : shape.methods) {
                        int score = takeoverScore(shape, m, dtoDesc, r.paramsClass);
                        if (score < 0) {
                            continue;
                        }
                        if (score > bestScore) {
                            best = shape;
                            bestScore = score;
                            bestCount = 1;
                            bestSig = shape.desc + "#" + m.name;
                        } else if (score == bestScore) {
                            bestCount++;
                        }
                        log.log("adapt-scan: takeover candidate " + shape.desc + "#" + m.name
                                + " score=" + score + " params=" + m.params.length
                                + " refs=" + m.refs);
                    }
                }
                if (bestCount == 1 && best != null) {
                    CandMethod chosen = null;
                    for (CandMethod m : best.methods) {
                        if (takeoverScore(best, m, dtoDesc, r.paramsClass) == bestScore) {
                            chosen = m;
                            break;
                        }
                    }
                    if (chosen != null) {
                        r.takeoverClass = className(best.desc);
                        r.takeoverMethod = chosen.name;
                    }
                } else {
                    problems.add("接管入口：" + (bestCount == 0 ? "无匹配候选" : "同分候选不唯一(" + bestCount + ")"));
                }
            } else {
                problems.add("接管入口：参数 DTO 未定位，无法硬校验");
            }

            Hit success = null;
            int successCount = 0;
            for (Hit h : hits) {
                if ((h.mask & BIT_SUCCESS) == 0) {
                    continue;
                }
                if ("V".equals(h.ret) && h.params.length >= 2
                        && h.params[0].equals(h.owner)
                        && h.params[1].startsWith("Lcom/tencent/mm/storage/")) {
                    successCount++;
                    success = h;
                }
            }
            if (successCount == 1) {
                r.sentClass = className(success.owner);
                r.sentMethod = success.name;
                r.messageClass = className(success.params[1]);
            } else {
                problems.add("成功信号：" + (successCount == 0 ? "无匹配候选" : "候选不唯一(" + successCount + ")"));
            }

            Hit locator = null;
            int locatorCount = 0;
            for (Hit h : hits) {
                if ((h.mask & BIT_LOCATOR) == 0) {
                    continue;
                }
                if ((h.access & 0x8) != 0 && h.params.length == 1
                        && "Ljava/lang/Class;".equals(h.params[0])
                        && h.ret.startsWith("L")) {
                    locatorCount++;
                    locator = h;
                }
            }
            if (locatorCount == 1) {
                r.locatorClass = className(locator.owner);
                r.locatorMethod = locator.name;
            } else {
                problems.add("服务定位器：" + (locatorCount == 0 ? "无匹配候选" : "候选不唯一(" + locatorCount + ")"));
            }

            r.problem = join(problems, "；");
            log.log("adapt-scan: result " + r);
            return r;
        }

        /** 返回 -1 表示不是接管候选；否则分数越高越可信。 */
        private int takeoverScore(ShapeClass shape, CandMethod m, String dtoDesc, String dtoClass) {
            if ((m.access & 0x8) == 0 || !"V".equals(m.ret)) {
                return -1;
            }
            if (m.params.length < 6 || m.params.length > 24) {
                return -1;
            }
            boolean hasDto = false;
            boolean hasRunnable = false;
            for (String p : m.params) {
                if (dtoDesc.equals(p)) {
                    hasDto = true;
                }
                if (RUNNABLE.equals(p)) {
                    hasRunnable = true;
                }
            }
            if (!hasDto || !hasRunnable) {
                return -1;
            }
            // 关键结构：旧直接实现本身命中 ImgSendLogic；新协程入口 new-instance 了命中锚点的逻辑类。
            int score = m.params.length;
            if ((m.mask & BIT_IMG) != 0) {
                score += 100;
            }
            for (String ref : m.refs) {
                if (isImgAnchorOwner(ref)) {
                    score += 30;
                    break;
                }
            }
            return score;
        }

        private boolean isImgAnchorOwner(String normalizedClass) {
            for (Hit h : hits) {
                if ((h.mask & BIT_IMG) != 0 && normalizedClass.equals(className(h.owner))) {
                    return true;
                }
            }
            return false;
        }

        private static boolean isListReturn(String ret) {
            return "Ljava/util/ArrayList;".equals(ret) || "Ljava/util/List;".equals(ret);
        }
    }

    private static final class Hit {
        String owner;
        String name;
        String ret;
        String[] params;
        int access;
        int mask;
        int insnsSize;
    }

    private static final class CandMethod {
        String name;
        String ret;
        String[] params;
        int access;
        int mask;
        final Set<String> refs = new LinkedHashSet<>();
    }

    private static final class ShapeClass {
        String desc;
        final List<CandMethod> methods = new ArrayList<>();
    }

    private static String join(List<String> parts, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sb.append(sep);
            }
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    private static String className(String desc) {
        if (desc == null || desc.length() < 2) {
            return "";
        }
        if (desc.charAt(0) == 'L' && desc.endsWith(";")) {
            return desc.substring(1, desc.length() - 1).replace('/', '.');
        }
        return desc.replace('/', '.');
    }

    private static String descriptor(String className) {
        return "L" + className.replace('.', '/') + ";";
    }

    /** 单个 dex 的内存视图；扫描完整个对象即可被 GC 回收。 */
    private static final class DexImage {
        final byte[] buf;
        final String name;
        final int stringIdsSize;
        final int stringIdsOff;
        final int typeIdsSize;
        final int typeIdsOff;
        final int protoIdsSize;
        final int protoIdsOff;
        final int methodIdsSize;
        final int methodIdsOff;
        final int fieldIdsSize;
        final int fieldIdsOff;
        final int classDefsSize;
        final int classDefsOff;

        final byte[] anchorMask;
        final String[] typeCache;
        final int appCompatType;
        final int hashMapType;
        final int[] pos = new int[1];

        DexImage(byte[] buf, String name, Logger log) {
            this.buf = buf;
            this.name = name;
            if (buf[0] != 'd' || buf[1] != 'e' || buf[2] != 'x' || buf[3] != '\n') {
                throw new IllegalArgumentException("not dex: " + name);
            }
            if (u4(0x28) != 0x12345678) {
                throw new IllegalArgumentException("unsupported endian: " + name);
            }
            stringIdsSize = u4(0x38);
            stringIdsOff = u4(0x3c);
            typeIdsSize = u4(0x40);
            typeIdsOff = u4(0x44);
            protoIdsSize = u4(0x48);
            protoIdsOff = u4(0x4c);
            fieldIdsSize = u4(0x50);
            fieldIdsOff = u4(0x54);
            methodIdsSize = u4(0x58);
            methodIdsOff = u4(0x5c);
            classDefsSize = u4(0x60);
            classDefsOff = u4(0x64);

            anchorMask = new byte[stringIdsSize];
            for (int i = 0; i < stringIdsSize; i++) {
                int m = matchAnchor(i);
                if (m != 0) {
                    anchorMask[i] = (byte) m;
                }
            }
            typeCache = new String[typeIdsSize];
            int ac = -1;
            int hm = -1;
            if (hasAnchor()) {
                for (int i = 0; i < typeIdsSize; i++) {
                    String t = typeName(i);
                    if (APP_COMPAT.equals(t)) {
                        ac = i;
                    } else if (HASH_MAP.equals(t)) {
                        hm = i;
                    }
                }
            }
            appCompatType = ac;
            hashMapType = hm;
        }

        private boolean hasAnchor() {
            for (byte b : anchorMask) {
                if (b != 0) {
                    return true;
                }
            }
            return false;
        }

        void scan(Findings out, Logger log) {
            if (!hasAnchor()) {
                return;
            }
            for (int ci = 0; ci < classDefsSize; ci++) {
                int o = classDefsOff + ci * 32;
                int classIdx = u4(o);
                int classDataOff = u4(o + 24);
                if (classDataOff == 0) {
                    continue;
                }
                scanClass(classIdx, classDataOff, out);
            }
        }

        private void scanClass(int classIdx, int classDataOff, Findings out) {
            pos[0] = classDataOff;
            int sf = uleb();
            int inf = uleb();
            int dm = uleb();
            int vm = uleb();

            int appCompatFields = 0;
            int hashMapFields = 0;
            for (int pass = 0; pass < 2; pass++) {
                int count = pass == 0 ? sf : inf;
                int idx = 0;
                for (int j = 0; j < count; j++) {
                    int diff = uleb();
                    uleb(); // access flags
                    idx += diff;
                    if (idx < 0 || idx >= fieldIdsSize) {
                        continue;
                    }
                    int typeIdx = u2(fieldIdsOff + idx * 8 + 2);
                    if (typeIdx == appCompatType) {
                        appCompatFields++;
                    } else if (typeIdx == hashMapType) {
                        hashMapFields++;
                    }
                }
            }
            int totalFields = sf + inf;
            boolean shape = appCompatFields >= 1 && hashMapFields >= 2 && totalFields <= 8;
            ShapeClass shapeClass = null;
            if (shape) {
                shapeClass = new ShapeClass();
                shapeClass.desc = typeName(classIdx);
            }
            List<String> refs = shape ? new ArrayList<String>() : null;

            for (int pass = 0; pass < 2; pass++) {
                int count = pass == 0 ? dm : vm;
                int idx = 0;
                for (int j = 0; j < count; j++) {
                    int diff = uleb();
                    int acc = uleb();
                    int codeOff = uleb();
                    idx += diff;
                    if (codeOff == 0 || idx < 0 || idx >= methodIdsSize) {
                        continue;
                    }
                    if (refs != null) {
                        refs.clear();
                    }
                    int mask = scanCode(codeOff, refs);
                    if (mask == 0 && shapeClass == null) {
                        continue;
                    }
                    int clsIdx = u2(methodIdsOff + idx * 8);
                    int protoIdx = u2(methodIdsOff + idx * 8 + 2);
                    int nameIdx = u4(methodIdsOff + idx * 8 + 4);
                    String owner = typeName(clsIdx);
                    String mname = string(nameIdx);
                    Proto proto = proto(protoIdx);
                    if (shapeClass != null) {
                        CandMethod cm = new CandMethod();
                        cm.name = mname;
                        cm.ret = proto.ret;
                        cm.params = proto.params;
                        cm.access = acc;
                        cm.mask = mask;
                        if (refs != null) {
                            cm.refs.addAll(refs);
                        }
                        shapeClass.methods.add(cm);
                    }
                    if (mask != 0) {
                        Hit h = new Hit();
                        h.owner = owner;
                        h.name = mname;
                        h.ret = proto.ret;
                        h.params = proto.params;
                        h.access = acc;
                        h.mask = mask;
                        h.insnsSize = u4(codeOff + 12);
                        out.hits.add(h);
                        out.rawHits++;
                    }
                }
            }
            if (shapeClass != null && !shapeClass.methods.isEmpty()) {
                out.shapes.add(shapeClass);
            }
        }

        private static final class Proto {
            String ret;
            String[] params;
        }

        private Proto proto(int protoIdx) {
            int o = protoIdsOff + protoIdx * 12;
            int retIdx = u4(o + 4);
            int paramsOff = u4(o + 8);
            Proto p = new Proto();
            p.ret = typeName(retIdx);
            if (paramsOff == 0) {
                p.params = new String[0];
            } else {
                int n = u4(paramsOff);
                p.params = new String[n];
                for (int i = 0; i < n; i++) {
                    p.params[i] = typeName(u2(paramsOff + 4 + i * 2));
                }
            }
            return p;
        }

        /** 扫描方法指令，返回锚点位；候选类同时收集 new-instance/const-class 引用的类型名。 */
        private int scanCode(int codeOff, List<String> refs) {
            int insnsSize = u4(codeOff + 12);
            int base = codeOff + 16;
            int mask = 0;
            int p = 0;
            while (p < insnsSize) {
                int u = u2(base + 2 * p);
                if (u == 0x0100) {
                    if (p + 2 > insnsSize) {
                        break;
                    }
                    int size = u2(base + 2 * p + 2);
                    p += 4 + 2 * size;
                    continue;
                }
                if (u == 0x0200) {
                    if (p + 2 > insnsSize) {
                        break;
                    }
                    int size = u2(base + 2 * p + 2);
                    p += 2 + 4 * size;
                    continue;
                }
                if (u == 0x0300) {
                    if (p + 4 > insnsSize) {
                        break;
                    }
                    int ew = u2(base + 2 * p + 2);
                    int n = u4(base + 2 * p + 4);
                    p += 4 + (ew * n + 1) / 2;
                    continue;
                }
                int op = u & 0xff;
                if (op == 0x1a) {
                    if (p + 1 >= insnsSize) {
                        break;
                    }
                    int si = u2(base + 2 * p + 2);
                    if (si >= 0 && si < anchorMask.length) {
                        mask |= anchorMask[si] & 0xff;
                    }
                    p += 2;
                    continue;
                }
                if (op == 0x1b) {
                    if (p + 2 >= insnsSize) {
                        break;
                    }
                    int si = u2(base + 2 * p + 2) | (u2(base + 2 * p + 4) << 16);
                    if (si >= 0 && si < anchorMask.length) {
                        mask |= anchorMask[si] & 0xff;
                    }
                    p += 3;
                    continue;
                }
                if (refs != null && (op == 0x22 || op == 0x1c)) {
                    if (p + 1 >= insnsSize) {
                        break;
                    }
                    int ti = u2(base + 2 * p + 2);
                    if (ti >= 0 && ti < typeIdsSize) {
                        refs.add(className(typeName(ti)));
                    }
                }
                p += width(op);
            }
            return mask;
        }

        /** 指令宽度（16-bit code units），按 Dalvik 指令格式逐 opcode 分类。 */
        private static int width(int op) {
            switch (op) {
                case 0x00: case 0x01: case 0x04: case 0x07:
                case 0x0a: case 0x0b: case 0x0c: case 0x0d: case 0x0e:
                case 0x0f: case 0x10: case 0x11: case 0x12:
                case 0x1d: case 0x1e: case 0x21: case 0x27: case 0x28:
                    return 1;
                case 0x03: case 0x06: case 0x09:
                case 0x14: case 0x17: case 0x1b:
                case 0x24: case 0x25: case 0x26:
                case 0x2a: case 0x2b: case 0x2c:
                case 0x6e: case 0x6f: case 0x70: case 0x71: case 0x72:
                case 0x74: case 0x75: case 0x76: case 0x77: case 0x78:
                case 0xfc: case 0xfd:
                    return 3;
                case 0x18:
                    return 5;
                case 0xfa: case 0xfb:
                    return 4;
                case 0xb0: case 0xb1: case 0xb2: case 0xb3: case 0xb4: case 0xb5:
                case 0xb6: case 0xb7: case 0xb8: case 0xb9: case 0xba: case 0xbb:
                case 0xbc: case 0xbd: case 0xbe: case 0xbf:
                case 0xc0: case 0xc1: case 0xc2: case 0xc3: case 0xc4: case 0xc5:
                case 0xc6: case 0xc7: case 0xc8: case 0xc9: case 0xca: case 0xcb:
                case 0xcc: case 0xcd: case 0xce: case 0xcf:
                    return 1;
                default:
                    if (op >= 0x7b && op <= 0x8f) {
                        return 1;
                    }
                    return 2;
            }
        }

        /** ASCII 锚点直接按 MUTF-8 字节比对，避免为全部字符串建对象。 */
        private int matchAnchor(int stringIdx) {
            int off = u4(stringIdsOff + stringIdx * 4);
            int p = off;
            // 跳过 uleb128 utf16_size
            while ((buf[p++] & 0x80) != 0) {
                // continue
            }
            int start = p;
            while (p < buf.length && buf[p] != 0) {
                p++;
            }
            int len = p - start;
            for (int i = 0; i < ANCHOR_BYTES.length; i++) {
                if (bytesEqual(buf, start, len, ANCHOR_BYTES[i])) {
                    return ANCHOR_BITS[i];
                }
            }
            return 0;
        }

        private static boolean bytesEqual(byte[] a, int off, int len, byte[] b) {
            if (len != b.length) {
                return false;
            }
            for (int i = 0; i < len; i++) {
                if (a[off + i] != b[i]) {
                    return false;
                }
            }
            return true;
        }

        private String string(int idx) {
            int off = u4(stringIdsOff + idx * 4);
            int p = off;
            while ((buf[p++] & 0x80) != 0) {
                // skip uleb128 utf16_size
            }
            int start = p;
            while (p < buf.length && buf[p] != 0) {
                p++;
            }
            return new String(buf, start, p - start, StandardCharsets.UTF_8);
        }

        private String typeName(int idx) {
            String t = typeCache[idx];
            if (t == null) {
                t = string(u4(typeIdsOff + idx * 4));
                typeCache[idx] = t;
            }
            return t;
        }

        private int uleb() {
            int p = pos[0];
            int result = 0;
            int shift = 0;
            while (true) {
                int b = buf[p++] & 0xff;
                result |= (b & 0x7f) << shift;
                if ((b & 0x80) == 0) {
                    break;
                }
                shift += 7;
            }
            pos[0] = p;
            return result;
        }

        private int u2(int off) {
            return (buf[off] & 0xff) | ((buf[off + 1] & 0xff) << 8);
        }

        private int u4(int off) {
            return (buf[off] & 0xff)
                    | ((buf[off + 1] & 0xff) << 8)
                    | ((buf[off + 2] & 0xff) << 16)
                    | ((buf[off + 3] & 0xff) << 24);
        }
    }
}
