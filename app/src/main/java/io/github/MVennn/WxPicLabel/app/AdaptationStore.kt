package io.github.MVennn.WxPicLabel.app

import android.content.Context
import io.github.MVennn.WxPicLabel.feature.adapt.AdaptationCodec

/** 设置页读取宿主进程最近一次上报的适配快照；不写回，也不把运行时快照混进用户配置。 */
object AdaptationStore {
    private const val PREFS = "wxpiclabel_friends"
    private const val KEY_TEXT = "adaptation_text"

    fun read(context: Context): AdaptationCodec.Snapshot {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TEXT, "") ?: ""
        return AdaptationCodec.decode(raw)
    }
}
