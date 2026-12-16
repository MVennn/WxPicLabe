package io.github.MVennn.WxPicLabel.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.MVennn.WxPicLabel.R
import io.github.MVennn.WxPicLabel.app.AdaptationStore
import io.github.MVennn.WxPicLabel.feature.adapt.AdaptationCodec
import io.github.MVennn.WxPicLabel.feature.adapt.DexDiscovery
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle

/** 发送设置入口行：主标题只说对象，副标题只报当前状态（版本 + 已适配/几项未适配）。 */
@Composable
internal fun adaptationEntrySummary(snapshot: AdaptationCodec.Snapshot): String {
    if (snapshot.source.isEmpty()) {
        return stringResource(R.string.adaptation_summary_none)
    }
    if (snapshot.complete()) {
        return stringResource(R.string.adaptation_summary_complete, snapshot.hostVersion)
    }
    return stringResource(
        R.string.adaptation_summary_incomplete,
        snapshot.hostVersion,
        adaptationMissingCount(snapshot.report),
    )
}

private fun adaptationMissingCount(report: DexDiscovery.Report): Int {
    var count = 0
    if (report.takeoverClass.isEmpty() || report.takeoverMethod.isEmpty() || report.paramsClass.isEmpty()) count++
    if (report.batchClass.isEmpty() || report.batchMethod.isEmpty() || report.paramsClass.isEmpty()) count++
    if (report.sentClass.isEmpty() || report.sentMethod.isEmpty() || report.messageClass.isEmpty()) count++
    if (report.locatorClass.isEmpty() || report.locatorMethod.isEmpty()) count++
    return count
}

/** 把内部定位角色翻成用户能懂的能力名；类名、方法名、DTO 和原因只留在日志/文档。 */
@Composable
private fun adaptationMissingLabels(report: DexDiscovery.Report): String {
    val miss = ArrayList<String>()
    if (report.takeoverClass.isEmpty() || report.takeoverMethod.isEmpty() || report.paramsClass.isEmpty()) {
        miss.add(stringResource(R.string.adaptation_item_takeover))
    }
    if (report.batchClass.isEmpty() || report.batchMethod.isEmpty() || report.paramsClass.isEmpty()) {
        miss.add(stringResource(R.string.adaptation_item_batch))
    }
    if (report.sentClass.isEmpty() || report.sentMethod.isEmpty() || report.messageClass.isEmpty()) {
        miss.add(stringResource(R.string.adaptation_item_sent))
    }
    if (report.locatorClass.isEmpty() || report.locatorMethod.isEmpty()) {
        miss.add(stringResource(R.string.adaptation_item_locator))
    }
    return miss.joinToString("、")
}

/** 三级页：适配状态。卡内只放可点的刷新行，结果/空态/未完成明细一律用 CardNote。 */
@Composable
internal fun ImgLabelAdaptationScreen() {
    val context = LocalContext.current
    var refreshTick by remember { mutableStateOf(0) }
    val snapshot = remember(refreshTick) { AdaptationStore.read(context) }
    val report = snapshot.report
    val refreshedText = stringResource(R.string.adaptation_refreshed)
    val statusNote = when {
        snapshot.source.isEmpty() -> stringResource(R.string.adaptation_note_none)
        snapshot.complete() && AdaptationCodec.SOURCE_KNOWN == snapshot.source ->
            stringResource(R.string.adaptation_note_known, snapshot.hostVersion)
        snapshot.complete() -> stringResource(R.string.adaptation_note_auto, snapshot.hostVersion)
        else -> stringResource(R.string.adaptation_note_incomplete, snapshot.hostVersion)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(8.dp))

        SmallTitle(stringResource(R.string.adaptation_state_title))
        Card(modifier = Modifier.cardPadding()) {
            BasicComponent(
                title = stringResource(R.string.adaptation_refresh),
                onClick = {
                    refreshTick++
                    Toast.makeText(context, refreshedText, Toast.LENGTH_SHORT).show()
                },
            )
            CardNote(statusNote)
        }

        if (!snapshot.source.isEmpty() && !snapshot.complete()) {
            Spacer(Modifier.height(8.dp))
            SmallTitle(stringResource(R.string.adaptation_missing_title))
            Card(modifier = Modifier.cardPadding()) {
                CardNote(stringResource(R.string.adaptation_missing_note, adaptationMissingLabels(report)))
            }
        }

        Spacer(Modifier.height(24.dp + LocalNavBarInset.current))
    }
}
