package io.github.MVennn.WxPicLabel.feature.imglabel

import io.github.MVennn.WxPicLabel.core.ConfigKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 图内次数标签的落点计算 —— 纯 JVM 可跑，不需要设备。
 *
 * 重点是三件「错了不会崩、只会悄悄难看」的事：
 *  - 配置里的默认值必须和绘制侧的默认一致（两边写死，漂移了没人发现）；
 *  - 九格坐标必须**始终落在画面内**，否则标签会被裁掉一半；
 *  - 认不出来的值必须收敛到默认角，而不是抛异常或者落到 (0,0)。
 */
class BadgePositionTest {

    @Test
    fun defaultMatchesConfigDefault() {
        assertEquals(
            "ConfigKeys.DEFAULT_IMG_LABEL_REPEAT_BADGE_POS 与 BadgePosition.DEFAULT 必须一致",
            BadgePosition.DEFAULT,
            ConfigKeys.DEFAULT_IMG_LABEL_REPEAT_BADGE_POS,
        )
    }

    @Test
    fun ninePositionsAllValid() {
        assertEquals("九宫格应该是九格", 9, BadgePosition.VALUES.size)
        assertEquals(
            "VALUES 里不该有重复编码",
            BadgePosition.VALUES.size,
            BadgePosition.VALUES.toSet().size,
        )
        BadgePosition.VALUES.forEach { assertTrue(it + " 应该被判为合法", BadgePosition.isValid(it)) }
    }

    @Test
    fun normalizeAcceptsPlainWords() {
        assertEquals(BadgePosition.MIDDLE_LEFT, BadgePosition.normalize("left"))
        assertEquals(BadgePosition.MIDDLE_RIGHT, BadgePosition.normalize("right"))
        assertEquals(BadgePosition.TOP_CENTER, BadgePosition.normalize("top"))
        assertEquals(BadgePosition.BOTTOM_CENTER, BadgePosition.normalize("bottom"))
        assertEquals(BadgePosition.MIDDLE_CENTER, BadgePosition.normalize("center"))
        assertEquals(BadgePosition.BOTTOM_RIGHT, BadgePosition.normalize(" BR "))
    }

    @Test
    fun normalizeFallsBackToDefault() {
        assertEquals(BadgePosition.DEFAULT, BadgePosition.normalize(null))
        assertEquals(BadgePosition.DEFAULT, BadgePosition.normalize(""))
        assertEquals(BadgePosition.DEFAULT, BadgePosition.normalize("乱写的"))
        assertFalse(BadgePosition.isValid("乱写的"))
    }

    @Test
    fun badgeTextStartsAtSecondRepeat() {
        assertEquals("第一次不该写字", "", BadgePosition.badgeText(0))
        assertEquals("第一次不该写字", "", BadgePosition.badgeText(1))
        assertEquals("+2", BadgePosition.badgeText(2))
        assertEquals("+3", BadgePosition.badgeText(3))
        assertEquals("+12", BadgePosition.badgeText(12))
    }

    @Test
    fun anchorsStayInsideImage() {
        val imgW = 1080
        val imgH = 1920
        val boxW = 160
        val boxH = 90
        val margin = 40
        BadgePosition.VALUES.forEach { code ->
            val xy = BadgePosition.anchor(code, imgW, imgH, boxW, boxH, margin)
            assertTrue(code + " 的 x 越界：" + xy[0], xy[0] >= 0 && xy[0] + boxW <= imgW)
            assertTrue(code + " 的 y 越界：" + xy[1], xy[1] >= 0 && xy[1] + boxH <= imgH)
        }
    }

    @Test
    fun cornersHugTheMargin() {
        val tl = BadgePosition.anchor(BadgePosition.TOP_LEFT, 1000, 1000, 100, 100, 30)
        assertEquals(30, tl[0])
        assertEquals(30, tl[1])

        val br = BadgePosition.anchor(BadgePosition.BOTTOM_RIGHT, 1000, 1000, 100, 100, 30)
        assertEquals(1000 - 100 - 30, br[0])
        assertEquals(1000 - 100 - 30, br[1])

        val center = BadgePosition.anchor(BadgePosition.MIDDLE_CENTER, 1000, 1000, 100, 100, 30)
        assertEquals(450, center[0])
        assertEquals(450, center[1])
    }

    @Test
    fun oversizedBoxIsClampedToOrigin() {
        val xy = BadgePosition.anchor(BadgePosition.BOTTOM_RIGHT, 100, 100, 400, 400, 10)
        assertEquals(0, xy[0])
        assertEquals(0, xy[1])
    }
}
