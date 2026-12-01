package io.github.MVennn.WxPicLabel.feature.imglabel;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 把「+2」「+3」画进图片本体，产出一份可以拿去发送的副本。
 *
 * <p>只画副本，不动原图 —— 原图是用户相册里的东西，模块不碰它；副本落在微信进程
 * 自己的缓存目录（{@code cache/badge/}），同进程直接能读，发完留在缓存里，
 * 同一张图下次再发（同一个 +N）可以直接复用。
 *
 * <p>三条必须处理的细节，都是踩出来的：
 * <ul>
 *   <li><b>方向</b>：手机照片常是「像素躺着 + EXIF 标记」，重新编码会丢 EXIF，
 *       不先转正就发出去会变成躺倒的图 —— 先按 {@link JpegExif} 转正再画；</li>
 *   <li><b>尺寸</b>：原图动辄 4000 万像素，直接解码会 OOM。按 4096 短采样解码，
 *       副本仍是高清，只是不再吃满堆；</li>
 *   <li><b>失败要静音</b>：画不出来（解码失败/内存不足/磁盘满）就回 {@code null}，
 *       调用方退回「附言里加 +N」，次数不能丢。</li>
 * </ul>
 */
public final class ImageBadge {

    /** 解码上限：超过这个短边就采样，避免 OOM。 */
    private static final int MAX_EDGE = 4096;

    private static final int JPEG_QUALITY = 92;

    /** 字号 = 短边 × 5.5%，再夹到 [20, 260] 像素。 */
    private static final float TEXT_RATIO = 0.055f;
    private static final float MIN_TEXT = 20f;
    private static final float MAX_TEXT = 260f;

    /** 文字与胶囊边的留白 = 字号 × 0.42。 */
    private static final float PAD_RATIO = 0.42f;

    /** 胶囊离画面边的距离 = 短边 × 3.5%。 */
    private static final float MARGIN_RATIO = 0.035f;

    /** 胶囊底色：70% 黑，压在亮图暗图上都读得清。 */
    private static final int FILL_COLOR = 0xB3000000;

    /** 胶囊描边：35% 白，让黑底在暗部也有个边。 */
    private static final int FRAME_COLOR = 0x59FFFFFF;

    private static final int TEXT_COLOR = 0xFFFFFFFF;

    private ImageBadge() {
    }

    /**
     * 生成带标签的副本。
     *
     * @param ctx     任意 Context（只用它的 cacheDir）
     * @param srcPath 原图本地路径
     * @param text    标签文字（「+2」这种；空串直接返回 null）
     * @param code    九格位置编码，见 {@link BadgePosition}
     * @return 副本文件；任何一步失败都回 {@code null}
     */
    public static File render(Context ctx, String srcPath, String text, String code) {
        if (ctx == null || srcPath == null || srcPath.isEmpty() || text == null || text.isEmpty()) {
            return null;
        }
        File src = new File(srcPath);
        if (!src.isFile() || src.length() <= 0L) {
            return null;
        }
        File dir = new File(ctx.getCacheDir(), "badge");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return null;
        }
        String pos = BadgePosition.normalize(code);
        // 键里带 mtime 与体积：同名文件被替换后自动换一份新副本，不会拿旧的顶上
        String key = Integer.toHexString((srcPath + "|" + src.lastModified() + "|" + src.length()
                + "|" + text + "|" + pos).hashCode());
        File dst = new File(dir, "badge_" + key + ".jpg");
        if (dst.isFile() && dst.length() > 0L) {
            return dst;
        }

        Bitmap decoded = null;
        Bitmap upright = null;
        Bitmap target = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(srcPath, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight);
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            decoded = BitmapFactory.decodeFile(srcPath, opts);
            if (decoded == null) {
                return null;
            }
            upright = upright(decoded, JpegExif.orientation(src));
            if (upright != decoded) {
                decoded.recycle();
                decoded = null;
            }
            target = upright.copy(Bitmap.Config.ARGB_8888, true);
            if (target == null) {
                return null;
            }
            draw(target, text, pos);
            if (!write(target, dst)) {
                return null;
            }
            return dst;
        } catch (Throwable t) {
            // 含 OutOfMemoryError：画不出来就静音退回，绝不把这一张拖垮
            return null;
        } finally {
            if (target != null) {
                target.recycle();
            }
            if (upright != null && upright != decoded) {
                upright.recycle();
            }
            if (decoded != null) {
                decoded.recycle();
            }
        }
    }

    /** 采样比：只按 2 的幂降，保住画质。 */
    private static int sampleSize(int w, int h) {
        int edge = Math.max(w, h);
        int sample = 1;
        while (edge / sample > MAX_EDGE) {
            sample *= 2;
        }
        return sample;
    }

    /** 按 EXIF 方向把像素转正；方向为 1 时原样返回。 */
    private static Bitmap upright(Bitmap src, int orientation) {
        Matrix m = new Matrix();
        switch (orientation) {
            case 2:
                m.setScale(-1f, 1f);
                break;
            case 3:
                m.setRotate(180f);
                break;
            case 4:
                m.setScale(1f, -1f);
                break;
            case 5:
                m.setRotate(90f);
                m.postScale(-1f, 1f);
                break;
            case 6:
                m.setRotate(90f);
                break;
            case 7:
                m.setRotate(-90f);
                m.postScale(-1f, 1f);
                break;
            case 8:
                m.setRotate(-90f);
                break;
            default:
                return src;
        }
        try {
            Bitmap out = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
            return out == null ? src : out;
        } catch (Throwable t) {
            return src;
        }
    }

    /** 把胶囊 + 文字画到图上（图已在原地）。 */
    private static void draw(Bitmap target, String text, String code) {
        int w = target.getWidth();
        int h = target.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float unit = Math.min(w, h);
        float textSize = Math.max(MIN_TEXT, Math.min(MAX_TEXT, unit * TEXT_RATIO));

        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(TEXT_COLOR);
        tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tp.setTextSize(textSize);
        tp.setTextAlign(Paint.Align.LEFT);
        Paint.FontMetrics fm = tp.getFontMetrics();

        float pad = textSize * PAD_RATIO;
        float boxW = tp.measureText(text) + pad * 2f;
        float boxH = (fm.descent - fm.ascent) + pad * 2f;
        int margin = Math.round(unit * MARGIN_RATIO);
        int[] xy = BadgePosition.anchor(code, w, h, Math.round(boxW), Math.round(boxH), margin);

        RectF box = new RectF(xy[0], xy[1], xy[0] + boxW, xy[1] + boxH);
        float radius = boxH / 2f;

        Canvas canvas = new Canvas(target);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setStyle(Paint.Style.FILL);
        bg.setColor(FILL_COLOR);
        canvas.drawRoundRect(box, radius, radius, bg);

        Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
        frame.setStyle(Paint.Style.STROKE);
        frame.setColor(FRAME_COLOR);
        frame.setStrokeWidth(Math.max(2f, textSize * 0.07f));
        canvas.drawRoundRect(box, radius, radius, frame);

        // 基线：盒子顶 + 留白 - ascent（ascent 是负数）
        float baseline = box.top + pad - fm.ascent;
        canvas.drawText(text, box.left + pad, baseline, tp);
    }

    /** 先写 .part 再改名：半截文件不会被下一次当成「已画好的副本」复用。 */
    private static boolean write(Bitmap target, File dst) {
        File tmp = new File(dst.getParentFile(), dst.getName() + ".part");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            if (!target.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                return false;
            }
            out.flush();
        } catch (Throwable t) {
            tmp.delete();
            return false;
        }
        if (dst.isFile() && !dst.delete()) {
            tmp.delete();
            return false;
        }
        if (!tmp.renameTo(dst)) {
            tmp.delete();
            return false;
        }
        return true;
    }

    /**
     * 把副本登记进系统媒体库，换一个 {@code content://} 地址出来。
     *
     * <p>为什么需要它：微信有些版本发图不读条目的「本地路径」字段，而是拿里面的
     * {@code content} Uri 去问媒体库要像素 —— 这时只改路径字段等于没改。先把副本
     * 插成一条自己的媒体记录，再把条目的 Uri 换过去，那条链路才读得到角标。
     *
     * <p>只在 API 29+ 做（{@code RELATIVE_PATH} 从这版开始有）：记录落在
     * {@code Pictures/WxPicLabelBadge/}，发完由 {@link #unpublish} 立刻删掉，
     * 相册里不会长期留痕。任何一步失败回 {@code null}，调用方仍按路径改写。
     */
    public static Uri publish(Context ctx, File file) {
        if (ctx == null || file == null || !file.isFile() || Build.VERSION.SDK_INT < 29) {
            return null;
        }
        Uri uri = null;
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, file.getName());
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            v.put(MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/WxPicLabelBadge");
            v.put(MediaStore.Images.Media.IS_PENDING, 1);
            uri = ctx.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) {
                return null;
            }
            try (InputStream in = new FileInputStream(file);
                 OutputStream out = ctx.getContentResolver().openOutputStream(uri)) {
                if (out == null) {
                    throw new IllegalStateException("no stream for " + uri);
                }
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                out.flush();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Images.Media.IS_PENDING, 0);
            ctx.getContentResolver().update(uri, done, null, null);
            return uri;
        } catch (Throwable t) {
            unpublish(ctx, uri);
            return null;
        }
    }

    /** 删掉 {@link #publish} 插进媒体库的那条记录；副本文件本身留在缓存里复用。 */
    public static void unpublish(Context ctx, Uri uri) {
        if (ctx == null || uri == null) {
            return;
        }
        try {
            ctx.getContentResolver().delete(uri, null, null);
        } catch (Throwable ignored) {
            // 删不掉只是相册里多一条记录，不影响已经发出去的图
        }
    }
}
