package io.github.MVennn.WxPicLabel.feature.imglabel;

import java.util.Locale;

/**
 * 图内次数标签的落点：九宫格。
 *
 * <p>「+2」「+3」这种标签压在画面哪一侧由用户自己挑 —— 有的图主体在中间，
 * 标在右下角不挡人；有的图整张是人脸，只能压到左上。所以这里给满九格，
 * 而不是只给「左/右/上/下/中」五个：五个位置在竖图上会把标签压在腰线上，
 * 九格才有真正的「贴边不压主体」。
 *
 * <p>这一层只做纯计算（不碰 Android 类），{@link ImageBadge} 拿它算出的坐标去画，
 * 单元测试也直接跑这一层。
 */
public final class BadgePosition {

    public static final String TOP_LEFT = "tl";
    public static final String TOP_CENTER = "tc";
    public static final String TOP_RIGHT = "tr";
    public static final String MIDDLE_LEFT = "ml";
    public static final String MIDDLE_CENTER = "mc";
    public static final String MIDDLE_RIGHT = "mr";
    public static final String BOTTOM_LEFT = "bl";
    public static final String BOTTOM_CENTER = "bc";
    public static final String BOTTOM_RIGHT = "br";

    /** 设置页单选菜单与校验共用的顺序：上排 → 中排 → 下排，从左到右。 */
    public static final String[] VALUES = {
            TOP_LEFT, TOP_CENTER, TOP_RIGHT,
            MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT,
            BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT,
    };

    /** 出厂位置：右下角 —— 压在角落上，最不容易挡主体。 */
    public static final String DEFAULT = BOTTOM_RIGHT;

    private BadgePosition() {
    }

    /**
     * 把任意写法收敛成 {@link #VALUES} 里的一个。
     *
     * <p>除了九个编码本身，还认 {@code left / right / top / bottom / center} ——
     * 手写导入的配置、旧版本回填的值都能落地，不必让用户去记编码。
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return DEFAULT;
        }
        String v = raw.trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) {
            return DEFAULT;
        }
        if ("left".equals(v) || "l".equals(v)) {
            return MIDDLE_LEFT;
        }
        if ("right".equals(v) || "r".equals(v)) {
            return MIDDLE_RIGHT;
        }
        if ("top".equals(v) || "t".equals(v)) {
            return TOP_CENTER;
        }
        if ("bottom".equals(v) || "b".equals(v)) {
            return BOTTOM_CENTER;
        }
        if ("center".equals(v) || "middle".equals(v) || "c".equals(v) || "m".equals(v)) {
            return MIDDLE_CENTER;
        }
        for (String code : VALUES) {
            if (code.equals(v)) {
                return code;
            }
        }
        return DEFAULT;
    }

    /** 只认九格里已有的编码（给设置页做「是不是合法值」的判定）。 */
    public static boolean isValid(String raw) {
        if (raw == null) {
            return false;
        }
        String v = raw.trim().toLowerCase(Locale.ROOT);
        for (String code : VALUES) {
            if (code.equals(v)) {
                return true;
            }
        }
        return false;
    }

    /** 标签文字：第 2 次起是「+2」「+3」，第 1 次与未累计是空串（调用方据此不画）。 */
    public static String badgeText(int n) {
        return n >= 2 ? "+" + n : "";
    }

    /**
     * 算标签盒子左上角。
     *
     * @param code   九格编码（内部先 {@link #normalize(String)}）
     * @param imgW   图片宽（像素）
     * @param imgH   图片高（像素）
     * @param boxW   标签盒子宽（像素）
     * @param boxH   标签盒子高（像素）
     * @param margin 离边距（像素），别为负
     * @return {@code {x, y}}；盒子比图还大时贴左上角，不出画
     */
    public static int[] anchor(String code, int imgW, int imgH, int boxW, int boxH, int margin) {
        String pos = normalize(code);
        int m = Math.max(0, margin);
        int w = Math.max(1, imgW);
        int h = Math.max(1, imgH);
        int bw = Math.max(0, boxW);
        int bh = Math.max(0, boxH);

        int left = m;
        int centerX = (w - bw) / 2;
        int right = w - bw - m;
        int top = m;
        int centerY = (h - bh) / 2;
        int bottom = h - bh - m;

        boolean toLeft = pos.endsWith("l");
        boolean toRight = pos.endsWith("r");
        boolean toTop = pos.startsWith("t");
        boolean toBottom = pos.startsWith("b");

        int x = toLeft ? left : (toRight ? right : centerX);
        int y = toTop ? top : (toBottom ? bottom : centerY);

        return new int[]{clamp(x, 0, Math.max(0, w - bw)), clamp(y, 0, Math.max(0, h - bh))};
    }

    private static int clamp(int v, int min, int max) {
        if (v < min) {
            return min;
        }
        return Math.min(v, max);
    }
}
