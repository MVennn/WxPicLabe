package io.github.MVennn.WxPicLabel.feature.imglabel

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * JPEG 方向标记的解析 —— 手拼字节，不依赖任何图片资源文件。
 *
 * 为什么值得单测：手机上大量照片是「像素横着存、靠 EXIF 标转正」的。
 * 重编码后 EXIF 会丢，如果这里没把方向读出来并在位图上转正，
 * 发出去的图就会躺着 —— 而这种错误只在小部分照片上出现，很容易漏测。
 */
class JpegExifTest {

    /** 造一张只有 APP1(EXIF) 段的「JPEG」：SOI + APP1 + EOI，够解析方向就够了。 */
    private fun jpegWithOrientation(orientation: Int, littleEndian: Boolean = true): ByteArray {
        val tiff = ByteArrayOutputStream()
        if (littleEndian) {
            tiff.write(byteArrayOf(0x49, 0x49))            // "II"
            tiff.write(byteArrayOf(0x2A, 0x00))            // 42
            tiff.write(byteArrayOf(0x08, 0x00, 0x00, 0x00)) // IFD0 偏移 = 8
            tiff.write(byteArrayOf(0x01, 0x00))            // 一个条目
            tiff.write(byteArrayOf(0x12, 0x01))            // tag 0x0112 = Orientation
            tiff.write(byteArrayOf(0x03, 0x00))            // type 3 = SHORT
            tiff.write(byteArrayOf(0x01, 0x00, 0x00, 0x00)) // count 1
            tiff.write(byteArrayOf(orientation.toByte(), 0x00, 0x00, 0x00))
            tiff.write(byteArrayOf(0x00, 0x00, 0x00, 0x00)) // 没有下一个 IFD
        } else {
            tiff.write(byteArrayOf(0x4D, 0x4D))            // "MM"
            tiff.write(byteArrayOf(0x00, 0x2A))
            tiff.write(byteArrayOf(0x00, 0x00, 0x00, 0x08))
            tiff.write(byteArrayOf(0x00, 0x01))
            tiff.write(byteArrayOf(0x01, 0x12))
            tiff.write(byteArrayOf(0x00, 0x03))
            tiff.write(byteArrayOf(0x00, 0x00, 0x00, 0x01))
            tiff.write(byteArrayOf(0x00, orientation.toByte(), 0x00, 0x00))
            tiff.write(byteArrayOf(0x00, 0x00, 0x00, 0x00))
        }
        val body = tiff.toByteArray()
        val payloadLen = 6 + body.size      // "Exif\0\0" + TIFF
        val segLen = payloadLen + 2         // 段长字段本身也算在内

        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))                     // SOI
        out.write(byteArrayOf(0xFF.toByte(), 0xE1.toByte()))                     // APP1
        out.write(byteArrayOf((segLen shr 8).toByte(), segLen.toByte()))         // 大端段长
        out.write("Exif".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0x00, 0x00))
        out.write(body)
        out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))                     // EOI
        return out.toByteArray()
    }

    @Test
    fun readsLittleEndianOrientation() {
        val bytes = jpegWithOrientation(6)
        assertEquals(6, JpegExif.orientation(bytes, bytes.size))
    }

    @Test
    fun readsBigEndianOrientation() {
        val bytes = jpegWithOrientation(8, littleEndian = false)
        assertEquals(8, JpegExif.orientation(bytes, bytes.size))
    }

    @Test
    fun firstOrientationIsNormal() {
        assertEquals("没有 EXIF 的图按「正常方向」处理", 1, JpegExif.orientation(byteArrayOf(1, 2, 3), 3))
    }

    @Test
    fun garbageDoesNotThrow() {
        val bytes = jpegWithOrientation(3)
        // 截断到中途：解析器要能安静地回 1，而不是抛数组越界
        assertEquals(1, JpegExif.orientation(bytes, bytes.size / 2))
        assertEquals(1, JpegExif.orientation(ByteArray(0), 0))
    }
}
