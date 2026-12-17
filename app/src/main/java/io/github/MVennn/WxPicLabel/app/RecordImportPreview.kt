package io.github.MVennn.WxPicLabel.app

import io.github.MVennn.WxPicLabel.feature.imglabel.RecordImport

/**
 * 展示层的待同步导入预览。
 *
 * 导入动作先写进本页的编辑队列，再由微信进程按 token 处理、回传 RecordStore 快照。
 * 快照到来前把尚未回传的整批重命名排到展示列表末尾，避免页面仍显示 0 条。
 * 只有本页仍持有最新 token、且该批还没有出现在快照里时才显示，快照到达后自然退场。
 */
internal object RecordImportPreview {
    const val BATCH_PREFIX = "i"

    fun merge(
        events: List<RecordStore.Event>,
        ops: Set<String>,
        queuedToken: String,
        appliedToken: String,
    ): List<RecordStore.Event> {
        if (queuedToken.isEmpty() || queuedToken == appliedToken) return events
        val delivered = events.asSequence()
            .map { it.batch }
            .filter { it.startsWith(BATCH_PREFIX) }
            .toHashSet()
        // token 来自 App 写入时的毫秒时间戳。已被后续 token 确认过的旧导入不能再预览，
        // 否则用户删掉导入记录后，下一次普通待同步操作会让旧批次“复活”。
        val appliedAtMs = appliedToken.toLongOrNull() ?: -1L
        val queuedAtMs = queuedToken.toLongOrNull() ?: Long.MAX_VALUE
        val batches = ops.asSequence()
            .filter { RecordImport.isImportOp(it) }
            .mapNotNull { RecordImport.parseOp(it) }
            .filter { it.at > appliedAtMs && it.at <= queuedAtMs && BATCH_PREFIX + it.id !in delivered }
            .sortedWith(compareBy<RecordImport.Batch> { it.at }.thenBy { it.id })
            .toList()
        if (batches.isEmpty()) return events
        val preview = ArrayList<RecordStore.Event>()
        for (batch in batches) {
            for ((index, entry) in batch.entries.withIndex()) {
                preview += RecordStore.Event(
                    seq = 0L,
                    // 去重看提交时刻 at，展示与复制归位看每条历史事件时刻。
                    at = batch.timeAt(index),
                    label = entry.label,
                    n = entry.n,
                    batch = BATCH_PREFIX + batch.id,
                )
            }
        }
        return events + preview
    }
}
