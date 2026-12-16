package io.github.MVennn.WxPicLabel.app

import io.github.MVennn.WxPicLabel.feature.imglabel.RepeatWindow

/**
 * 把一组发送事件还原成可粘贴的「重命名」文本：一行一条。
 *
 * 追加口径与发送端一致：只有重复图片追加次数开关开启、该条记录本身已经累计到第 2 次
 * 及以上（[RecordStore.Event.n] >= 2），并且它的发送时刻落在当前设置的时段内，才拼
 * ` +N`。只有第 1 次（或未累计）的记录保持原样；时段内、时段外的判断用事件时间，
 * 不是复制时的当下时间。
 */
object RecordCopy {
    fun text(
        events: List<RecordStore.Event>,
        repeatOn: Boolean,
        window: RepeatWindow,
    ): String = events.joinToString("\n") { ev ->
        val suffix = if (repeatOn && ev.n >= 2 && window.contains(ev.at)) " +${ev.n}" else ""
        ev.label + suffix
    }
}
