package com.kai.shadowray.updates

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.*
import com.kai.shadowray.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 定时查询与下载分开调度，非 Wi-Fi 网络也能查新，安装只由前台用户触发。 */
class AppUpdateWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    private val store = UpdateStore(context)
    private val periodic = inputData.getBoolean("periodic", false)
    private val background = inputData.getBoolean("background", false)
    private val wanted = inputData.getString("sha")

    override fun doWork(): Result = synchronized(lock) {
        if (isStopped || (periodic && !store.automatic)) return@synchronized Result.success()
        try {
            if (wanted == null) checkRelease() else download(wanted)
        } catch (_: IOException) {
            if (!isStopped) store.message(if (wanted == null) "检查失败，请稍后重试" else "下载中断，已保留进度")
            if (runAttemptCount < 2 && (periodic || background)) Result.retry() else Result.failure()
        } catch (_: Exception) {
            if (!isStopped) store.message(if (wanted == null) "没有找到可验证的发布信息" else "安装包校验失败，请重新下载")
            Result.failure()
        }
    }

    private fun checkRelease(): Result {
        val beta = store.beta
        val info = UpdateTransfer.latest(beta)
        if (isStopped || store.beta != beta || (periodic && !store.automatic)) return Result.success()
        val newer = info.newerThan(BuildConfig.VERSION_NAME)
        store.prepare(if (newer) info else null)
        store.save(info)
        if (newer && periodic && store.wifi && store.official() && !store.apk(info).exists()) {
            fetch(applicationContext, info, automatic = true)
        }
        return Result.success()
    }

    private fun onWifi(): Boolean {
        val cm = applicationContext.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun download(sha: String): Result {
        val info = store.current()?.takeIf { it.sha == sha && it.newerThan(BuildConfig.VERSION_NAME) }
            ?: return Result.success()
        if (!store.official() || (background && (!store.wifi || !store.automatic))) return Result.success()
        if (background && !onWifi()) return Result.retry()
        store.prepare(info)
        val target = store.apk(info)
        if (target.exists() && UpdateTransfer.matches(target, info) && store.acceptable(target, info))
            return Result.success()
        target.delete()
        val part = store.part(info)
        var previous = -1
        store.message("")
        UpdateTransfer.download(info, part) { bytes ->
            if (isStopped) throw IOException()
            val percent = (bytes * 100 / info.size).toInt()
            if (percent != previous) {
                if (background && (!store.wifi || !store.automatic || !onWifi())) throw IOException()
                setProgressAsync(workDataOf("percent" to percent))
                previous = percent
            }
        }
        if (isStopped || store.current()?.sha != sha) return Result.success()
        if (!store.acceptable(part, info)) {
            part.delete()
            store.message("包名、版本或发布签名不匹配，已拒绝安装")
            return Result.failure()
        }
        check(part.renameTo(target))
        store.message("已验证，等待手动安装")
        return Result.success()
    }

    companion object {
        private val lock = Any()
        const val TAG = "app-update"
        const val DOWNLOAD = "app-download"
        private const val DAILY = "app-daily"
        private const val MANUAL = "app-check"

        fun schedule(context: Context) {
            val store = UpdateStore(context)
            val wm = WorkManager.getInstance(context)
            if (!store.automatic || !store.wifi) wm.cancelUniqueWork("app-auto-download")
            if (!store.automatic) {
                wm.cancelUniqueWork(DAILY)
                return
            }
            val request = PeriodicWorkRequestBuilder<AppUpdateWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("periodic" to true)).addTag(TAG).build()
            wm.enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun checkNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<AppUpdateWorker>().addTag(TAG).build()
            WorkManager.getInstance(context).enqueueUniqueWork(MANUAL, ExistingWorkPolicy.KEEP, request)
        }

        internal fun fetch(context: Context, info: Release, automatic: Boolean = false) {
            val wm = WorkManager.getInstance(context)
            val request = OneTimeWorkRequestBuilder<AppUpdateWorker>().addTag(TAG).addTag(DOWNLOAD)
                .setInputData(workDataOf("sha" to info.sha, "background" to automatic))
            if (automatic) request.setConstraints(Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED).build())
            else wm.cancelUniqueWork("app-auto-download")
            wm.enqueueUniqueWork(if (automatic) "app-auto-download" else DOWNLOAD,
                if (automatic) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request.build())
        }
    }
}
