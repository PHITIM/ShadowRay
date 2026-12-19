package com.kai.shadowray.updates

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.core.content.edit
import com.kai.shadowray.BuildConfig
import java.io.File
import java.security.MessageDigest

/** 元数据只保存在本机。文件名由摘要生成，切换通道后不会续传到另一个版本。 */
internal class UpdateStore(private val context: Context) {
    val prefs = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    val automatic get() = prefs.getBoolean("auto", true)
    val wifi get() = prefs.getBoolean("wifi", true)
    val beta get() = prefs.getBoolean("beta", false)
    private val root = File(context.cacheDir, "app-updates")
    private val verified = File(root, "verified")
    fun part(info: Release) = File(root, "${info.sha}.partial.apk")
    fun apk(info: Release) = File(verified, "${info.sha}.apk")

    fun current(): Release? = Release(
        prefs.getString("tag", "").orEmpty(), prefs.getString("notes", "").orEmpty(),
        prefs.getLong("size", 0L), prefs.getString("sha", "").orEmpty(), prefs.getBoolean("preview", false)
    ).takeIf { it.valid && (!it.preview || beta) }

    fun save(info: Release) {
        prefs.edit {
            putString("tag", info.tag)
            putString("notes", info.notes)
            putLong("size", info.size)
            putString("sha", info.sha)
            putBoolean("preview", info.preview)
            putLong("checked", System.currentTimeMillis())
            putString("message", "")
        }
    }

    fun message(text: String) = prefs.edit { putString("message", text) }

    fun prepare(info: Release?) {
        check(verified.isDirectory || verified.mkdirs())
        root.listFiles()?.filter { it.isFile && it != info?.let(::part) }?.forEach { it.delete() }
        verified.listFiles()?.filter { it.isFile && it != info?.let(::apk) }?.forEach { it.delete() }
    }

    @Suppress("DEPRECATION")
    fun official(): Boolean = !BuildConfig.DEBUG && runCatching {
        signedByPublisher(context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES))
    }.getOrDefault(false)

    private fun signedByPublisher(pkg: PackageInfo): Boolean {
        val signer = pkg.signingInfo?.apkContentsSigners?.singleOrNull() ?: return false
        val digest = MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
        return digest.joinToString("") { "%02x".format(it) } ==
            "f15b80ec6828ae869bbfe266fe971b7b691d0adb6c0a8f45c71ca5b1be7687fb"
    }

    /** 校验发布证书和版本，拒绝跨包安装、同版本重装以及降级。 */
    @Suppress("DEPRECATION")
    fun acceptable(file: File, info: Release): Boolean {
        if (!official() || !info.newerThan(BuildConfig.VERSION_NAME)) return false
        val pkg = context.packageManager.getPackageArchiveInfo(file.absolutePath,
            PackageManager.GET_SIGNING_CERTIFICATES) ?: return false
        return pkg.packageName == context.packageName && pkg.versionName == info.version &&
            pkg.longVersionCode > BuildConfig.VERSION_CODE.toLong() && signedByPublisher(pkg)
    }

    /** 用户点击时再次检查磁盘内容，只给系统安装流程授予单个 APK 的临时读取权限。 */
    fun installIntent(info: Release): Intent {
        val file = apk(info)
        check(current()?.sha == info.sha && UpdateTransfer.matches(file, info) && acceptable(file, info))
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
