package io.github.MVennn.WxPicLabel.feature.imglabel;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

/**
 * 读 JPEG 的 EXIF 方向标记（1–8）。
 *
 * <p>为什么要自己读：手机拍的照片九成是「躺着的像素 + 一条方向标记」，相册显示时按
 * 标记转正。模块把图重新编码成副本时 EXIF 会丢，不先把像素转正的话，发出去的横图会
 * 变成躺倒的。{@code android.media.ExifInterface} 在新系统上被挪去了 androidx 依赖，
 * 这里只认这一段固定结构，几十行就够，也不必多引一个库。
 *
 * <p>纯字节解析、不碰 Android 类，单元测试可以直接喂一段手工拼的 JPEG 头。
 */
public final class JpegExif {

    /** 只扫文件头这几十 KB：APP1 永远在 SOI 之后，图片数据前面最多几个段。 */
    private static final int MAX_SCAN = 256 * 1024;

    /** EXIF 里方向标记的 tag。 */
    private static final int TAG_ORIENTATION = 0x0112;

    private JpegExif() {
    }

    /** 读文件的 EXIF 方向；读不到（不是 JPEG / 没有 EXIF / 文件坏了）一律回 1（正常）。 */
    public static int orientation(File file) {
        if (file == null || !file.isFile()) {
            return 1;
        }
        byte[] head = new byte[MAX_SCAN];
        int len = 0;
        try (InputStream in = new FileInputStream(file)) {
            int read;
            while (len < head.length && (read = in.read(head, len, head.length - len)) > 0) {
                len += read;
            }
        } catch (Throwable t) {
            return 1;
        }
        return orientation(head, len);
    }

    /** 从一段 JPEG 头部字节里读方向；{@code len} 是有效长度。 */
    public static int orientation(byte[] data, int len) {
        if (data == null || len < 4) {
            return 1;
        }
        if ((data[0] & 0xFF) != 0xFF || (data[1] & 0xFF) != 0xD8) {
            return 1;
        }
        int pos = 2;
        while (pos + 4 <= len) {
            if ((data[pos] & 0xFF) != 0xFF) {
                pos++;
                continue;
            }
            int marker = data[pos + 1] & 0xFF;
            // 0xFF 是填充字节（段与段之间可以有任意多个），0xD8/01 这类没有长度字段
            if (marker == 0xFF) {
                pos++;
                continue;
            }
            if (marker == 0xD8 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                pos += 2;
                continue;
            }
            if (marker == 0xDA) {
                // 压缩图像数据开始，后面不会再有 APP1
                return 1;
            }
            int segLen = ((data[pos + 2] & 0xFF) << 8) | (data[pos + 3] & 0xFF);
            if (segLen < 2) {
                return 1;
            }
            if (marker == 0xE1 && pos + 10 <= len
                    && data[pos + 4] == 'E' && data[pos + 5] == 'x' && data[pos + 6] == 'i'
                    && data[pos + 7] == 'f' && data[pos + 8] == 0 && data[pos + 9] == 0) {
                return parseTiff(data, len, pos + 10);
            }
            pos += 2 + segLen;
        }
        return 1;
    }

    /** 解析 APP1 里的 TIFF 头，只找方向那一条。 */
    private static int parseTiff(byte[] d, int len, int start) {
        if (start + 8 > len) {
            return 1;
        }
        boolean little;
        if (d[start] == 'I' && d[start + 1] == 'I') {
            little = true;
        } else if (d[start] == 'M' && d[start + 1] == 'M') {
            little = false;
        } else {
            return 1;
        }
        if (read16(d, start + 2, little) != 0x2A) {
            return 1;
        }
        long ifdOff = read32(d, start + 4, little);
        long ifd = start + ifdOff;
        if (ifd <= 0 || ifd + 2 > len) {
            return 1;
        }
        int count = read16(d, (int) ifd, little);
        for (int i = 0; i < count; i++) {
            int entry = (int) ifd + 2 + i * 12;
            if (entry + 12 > len) {
                return 1;
            }
            if (read16(d, entry, little) != TAG_ORIENTATION) {
                continue;
            }
            int type = read16(d, entry + 2, little);
            long cnt = read32(d, entry + 4, little);
            if (type != 3 || cnt < 1) {
                // 不是 SHORT：没见过这种写法，当没有标记处理
                return 1;
            }
            int value = read16(d, entry + 8, little);
            return value >= 1 && value <= 8 ? value : 1;
        }
        return 1;
    }

    private static int read16(byte[] d, int off, boolean little) {
        if (off < 0 || off + 2 > d.length) {
            return 0;
        }
        int b0 = d[off] & 0xFF;
        int b1 = d[off + 1] & 0xFF;
        return little ? (b1 << 8) | b0 : (b0 << 8) | b1;
    }

    private static long read32(byte[] d, int off, boolean little) {
        if (off < 0 || off + 4 > d.length) {
            return 0L;
        }
        long b0 = d[off] & 0xFFL;
        long b1 = d[off + 1] & 0xFFL;
        long b2 = d[off + 2] & 0xFFL;
        long b3 = d[off + 3] & 0xFFL;
        return little ? (b3 << 24) | (b2 << 16) | (b1 << 8) | b0
                : (b0 << 24) | (b1 << 16) | (b2 << 8) | b3;
    }
}
