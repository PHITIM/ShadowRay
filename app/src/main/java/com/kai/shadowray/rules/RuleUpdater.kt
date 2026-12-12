package com.kai.shadowray.rules

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.work.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URL
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

private const val REPO = "Loyalsoldier/v2ray-rules-dat"
private const val CDN = "https://cdn.jsdelivr.net/gh/$REPO@release"

/** 固定使用任务开始时选定的网络，避免下载中途自动切换网络。 */
internal class RuleDownload(private val network: Network, private val cancelled: () -> Boolean) {
    /** 发起请求前检查取消状态，读取完成或失败都要断开连接。 */
    private fun <T> request(url: String, read: (InputStream) -> T): T {
        check(!cancelled())
        val connection = network.openConnection(URL(url)) as HttpsURLConnection
        try {
            connection.connectTimeout = 9000
            connection.readTimeout = 20000
            connection.useCaches = false
            connection.setRequestProperty("User-Agent", "ShadowRay-Android")
            check(connection.responseCode == 200)
            return connection.inputStream.use(read)
        } finally { connection.disconnect() }
    }

    /** 限制版本元数据的大小，规则文件本身由流式解析器处理。 */
    private fun text(url: String) = request(url) { input ->
        val data = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(data.size() + n <= 1024 * 1024)
            data.write(buffer, 0, n)
        }
        data.toString("UTF-8")
    }

    data class Release(val tag: String, val hashes: Map<String, String>)

    /** 优先从 GitHub 获取版本和摘要，失败后从镜像查询版本号。 */
    fun latest(): Release {
        return try {
            val info = JSONObject(text("https://api.github.com/repos/$REPO/releases/latest"))
            val tag = info.getString("tag_name")
            require(tag.matches(RuleStore.TAG))
            val assets = info.getJSONArray("assets")
            val checksums = (0 until assets.length()).associate { index ->
                val asset = assets.getJSONObject(index)
                asset.getString("name") to asset.optString("digest").removePrefix("sha256:")
            }
            Release(tag, checksums)
        } catch (_: Exception) {
            val versions = JSONObject(text("https://data.jsdelivr.com/v1/package/gh/$REPO")).getJSONArray("versions")
            val tag = (0 until versions.length()).map { versions.getString(it) }
                .filter { it.matches(RuleStore.TAG) }.maxOrNull() ?: error("Missing release")
            Release(tag, emptyMap())
        }
    }

    /** 按同一发行版本依次下载 IP 和域名规则。 */
    fun fetch(release: Release, directory: File) {
        require(release.tag.matches(RuleStore.TAG))
        val root = "https://github.com/$REPO/releases/download/${release.tag}"
        val sha = Regex("[a-f0-9]{64}")
        for (name in RulePack.files.keys) {
            // 即使镜像缓存过期，下载结果也必须匹配目标发行版的摘要。
            val digest = release.hashes[name]?.takeIf { it.matches(sha) }
                ?: text("$root/$name.sha256sum").trim().substringBefore(" ")
            require(digest.matches(sha))
            val dest = File(directory, name)
            fun download(base: String) = request("$base/$name") { RulePack.extract(it, dest, digest) }
            try { download(root) } catch (_: Exception) { download(CDN) }
        }
    }
}

/** 手动和定时任务共用更新流程，串行访问暂存目录。 */
class RuleUpdater(context: Context, params: WorkerParameters) : Worker(context, params) {
    /** 每次运行重新读取偏好，处理排队期间用户关闭自动更新的情况。 */
    override fun doWork(): Result = synchronized(mutex) {
        val store = RuleStore(applicationContext)
        val periodic = inputData.getBoolean("periodic", false)
        if (periodic && !store.auto) return Result.success()
        val cm = applicationContext.getSystemService(ConnectivityManager::class.java)
        val network = cm.activeNetwork
        val wifi = network != null && cm.getNetworkCapabilities(network)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        fun note(value: String) { store.prefs.edit().putString("status", value).apply() }
        if (network == null || (store.wifi && !wifi)) {
            note(if (store.wifi) "等待 Wi-Fi 连接" else "网络不可用")
            return if (periodic) Result.retry() else Result.failure()
        }
        // 下载和校验均在暂存目录完成，不就地改写正在使用的文件。
        val stage = File(applicationContext.noBackupFilesDir, "rules-staging")
        try {
            val client = RuleDownload(network) { isStopped || (store.wifi && !wifi) || (periodic && !store.auto) }
            val release = client.latest()
            val current = store.version
            if (release.tag > current) {
                note("正在下载并校验规则…")
                if (stage.exists()) check(stage.deleteRecursively())
                check(stage.mkdir())
                client.fetch(release, stage)
                if (isStopped || (periodic && !store.auto)) return Result.success()
                // 所有文件均已校验，发布后下次连接才加载新版。
                store.publish(release.tag, stage)
            }
            store.prefs.edit().putLong("checked", System.currentTimeMillis()).putString("status",
                if (release.tag > current) "已更新，下次连接生效" else "已是最新版本").apply()
            Result.success()
        } catch (_: Exception) {
            note("更新未完成，继续使用原规则")
            if (periodic && runAttemptCount < 3) Result.retry() else Result.failure()
        } finally {
            stage.deleteRecursively()
        }
    }

    companion object {
        private val mutex = Any()
        const val TAG = "rule-refresh"
        private const val DAILY = "rules-daily"
        private const val MANUAL = "rules-now"

        /** 使用唯一的周期任务避免重复调度，关闭自动更新时取消它。 */
        fun schedule(context: Context) {
            val manager = WorkManager.getInstance(context)
            if (!RuleStore(context).auto) {
                manager.cancelUniqueWork(DAILY)
                return
            }
            val request = PeriodicWorkRequestBuilder<RuleUpdater>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .setInputData(workDataOf("periodic" to true)).addTag(TAG).build()
            manager.enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** 短时间内多次手动检查只保留一个待执行任务。 */
        fun checkNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(MANUAL, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<RuleUpdater>().addTag(TAG).build())
        }
    }
}
