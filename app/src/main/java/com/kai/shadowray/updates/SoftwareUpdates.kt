package com.kai.shadowray.updates

import android.content.Intent
import androidx.core.net.toUri
import androidx.core.content.edit
import androidx.compose.ui.draw.rotate
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.kai.shadowray.BuildConfig
import com.kai.shadowray.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** 首页入口保持紧凑，展开后显示版本、渠道、下载进度和安装操作。 */
@Composable
internal fun SoftwareUpdates(vpnBusy: Boolean) {
    val context = LocalContext.current
    val store = remember(context) { UpdateStore(context.applicationContext) }
    val wm = remember(context) { WorkManager.getInstance(context) }
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var verifying by remember { mutableStateOf(false) }
    var showNotes by remember { mutableStateOf(false) }
    var values by remember { mutableStateOf(store.prefs.all) }
    DisposableEffect(store) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, _ ->
            values = prefs.all
        }
        store.prefs.registerOnSharedPreferenceChangeListener(listener)
        values = store.prefs.all
        onDispose { store.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val jobs by remember(wm) { wm.getWorkInfosByTagFlow(AppUpdateWorker.TAG) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val running = jobs.firstOrNull { it.state == WorkInfo.State.RUNNING }
    val downloading = running?.tags?.contains(AppUpdateWorker.DOWNLOAD) == true
    val waiting = jobs.any { it.state == WorkInfo.State.ENQUEUED && AppUpdateWorker.DOWNLOAD in it.tags }
    val busy = running != null || verifying
    val info = remember(values) { store.current() }
    val update = info?.takeIf { it.newerThan(BuildConfig.VERSION_NAME) }
    val official = remember(store) { store.official() }
    val ready = update != null && store.apk(update).isFile
    val percent = running?.progress?.getInt("percent", 0) ?: 0
    val auto = values["auto"] as? Boolean ?: true
    val wifi = values["wifi"] as? Boolean ?: true
    val beta = values["beta"] as? Boolean ?: false
    val status = when {
        verifying -> "正在复核安装包…"
        downloading -> if (percent == 100) "校验中…" else "下载 $percent%"
        running != null -> "正在检查…"
        ready -> "可安装 ${update?.tag}"
        update != null -> "发现新版 ${update.tag}"
        info != null && info.version != BuildConfig.VERSION_NAME -> "暂无更高版本"
        info != null -> "已是最新版本"
        else -> "检查更新"
    }

    /** 下载不会关闭 VPN。只有点击按钮并通过校验后，才向系统请求安装。 */
    fun install(release: Release) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permission = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
            runCatching { context.startActivity(permission) }
                .onSuccess { store.message("授权后请返回并再次点击安装") }
                .onFailure { store.message("请在系统设置中允许此应用安装未知应用") }
            return
        }
        verifying = true
        scope.launch {
            try {
                val intent = withContext(Dispatchers.IO) {
                    runCatching { store.installIntent(release) }.getOrElse {
                        store.apk(release).delete()
                        null
                    }
                }
                if (intent == null) store.message("安装包复核失败，请重新下载")
                else runCatching { context.startActivity(intent) }
                    .onSuccess { store.message("请在系统安装界面确认；取消后可再次安装") }
                    .onFailure { store.message("无法打开系统安装器，请检查安装权限") }
            } finally { verifying = false }
        }
    }

    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("软件更新", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(status, color = Ice, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(6.dp))
                Icon(ShadowRayIcons.Next, if (expanded) "收起" else "展开", Modifier.size(18.dp).rotate(if (expanded) 90f else 0f), tint = Pearl)
            }
            if (expanded) Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp)) {
                Text("当前版本  v${BuildConfig.VERSION_NAME}" + (info?.let { "    最新版本  ${it.tag}" } ?: ""), color = Pearl)
                (values["checked"] as? Long)?.let {
                    val date = android.text.format.DateUtils.formatDateTime(context, it,
                        android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME)
                    Text("上次检查  $date", color = Pearl, style = MaterialTheme.typography.bodySmall)
                }
                if (update != null) {
                    Text(String.format(Locale.US, "通用安装包  %.1f MiB", update.size / 1048576.0),
                        color = Pearl, style = MaterialTheme.typography.bodySmall)
                    if (update.notes.isNotBlank()) TextButton(onClick = { showNotes = true }) { Text("查看更新日志") }
                    if (downloading) {
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth(), color = Ice)
                        TextButton(onClick = {
                            wm.cancelAllWorkByTag(AppUpdateWorker.DOWNLOAD)
                            store.message("已暂停，可继续下载")
                        }) { Text("暂停下载") }
                    } else if (!official) {
                        Text("当前签名与公开版不同，无法覆盖安装。请保留节点备份，切勿直接卸载。", color = Pearl)
                    } else if (ready) {
                        Text(if (vpnBusy) "安装将中断 VPN，其他应用可能恢复直连。请先保存工作。"
                            else "安装需系统确认，取消后仍可继续使用当前版本。", color = Pearl)
                        Button(onClick = { install(update) }, enabled = !busy) { Text("安装更新") }
                    } else {
                        if (waiting) Text("等待非计费 Wi-Fi，可手动改用当前网络", color = Pearl)
                        val resume = store.part(update).length() > 0
                        Button(onClick = { AppUpdateWorker.fetch(context, update) }, enabled = !busy) {
                            Text(if (resume) "使用当前网络继续下载" else "使用当前网络下载")
                        }
                    }
                }
                val message = values["message"] as? String
                if (!busy && !message.isNullOrBlank()) Text(message, color = Ice, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { AppUpdateWorker.checkNow(context) }, enabled = !busy) { Text("立即检查") }
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, ReleaseFeed.HISTORY.toUri())) }
                            .onFailure { store.message("无法打开浏览器") }
                    }) { Text("历史版本") }
                }
                HorizontalDivider()
                UpdateSwitch("每 24 小时自动检查", auto, !busy) {
                    store.prefs.edit { putBoolean("auto", it) }
                    AppUpdateWorker.schedule(context)
                }
                UpdateSwitch("非计费 Wi-Fi 自动下载", wifi && official, auto && official && !busy) {
                    store.prefs.edit { putBoolean("wifi", it) }
                    AppUpdateWorker.schedule(context)
                }
                UpdateSwitch("接收测试版", beta, !busy) {
                    wm.cancelAllWorkByTag(AppUpdateWorker.DOWNLOAD)
                    store.prefs.edit { putBoolean("beta", it).remove("tag").remove("checked").remove("message") }
                    AppUpdateWorker.checkNow(context)
                }
                Text("来源 GitHub Releases · 安装前核验 SHA-256 和签名", color = Pearl,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (showNotes && update != null) AlertDialog(
        onDismissRequest = { showNotes = false },
        title = { Text("更新日志 · ${update.tag}") },
        text = { Text(ReleaseFeed.plainNotes(update.notes), Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { showNotes = false }) { Text("关闭") } }
    )
}

@Composable
private fun UpdateSwitch(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = change, enabled = enabled)
    }
}
