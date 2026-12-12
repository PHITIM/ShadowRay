package com.kai.shadowray.rules

import android.content.Context
import java.io.File

/** 按版本隔离规则目录，保留内置规则和上一个可回退版本。 */
class RuleStore(private val context: Context) {
    val prefs = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
    val auto get() = prefs.getBoolean("auto", true)
    val wifi get() = prefs.getBoolean("wifi", true)
    val version get() = maxOf(BUILTIN, prefs.getString("version", null)?.takeIf { it.matches(TAG) } ?: BUILTIN)
    private val root get() = context.noBackupFilesDir

    /** 版本号参与目录名构造，使用前必须符合固定格式。 */
    fun directory(tag: String): File {
        require(tag.matches(TAG))
        return File(root, "routes-$tag")
    }

    /** 首次连接或内置文件损坏时，从安装包重新释放并校验规则。 */
    fun builtin(): File {
        val dir = directory(BUILTIN)
        check(dir.isDirectory || dir.mkdirs())
        for (name in RulePack.files.keys) {
            val file = File(dir, name)
            if (file.isFile && RulePack.hash(file) == hashes.getValue(name)) continue
            val temp = File.createTempFile("rule", ".tmp", dir)
            try {
                context.assets.open(name).use { input -> temp.outputStream().use { input.copyTo(it) } }
                check(RulePack.hash(temp) == hashes.getValue(name) && temp.renameTo(file))
            } finally { temp.delete() }
        }
        return dir
    }

    /** 检查当前版本的各个文件是否与发布时保存的摘要一致。 */
    private fun valid(tag: String) = runCatching {
        val dir = directory(tag)
        RulePack.files.keys.all { name ->
            val file = File(dir, name)
            file.isFile && RulePack.hash(file) == File(dir, "$name.sha256").readText()
        }
    }.getOrDefault(false)

    /** 连接前选择可用版本，磁盘文件不完整时自动回退。 */
    fun prepare(): File {
        val tag = version
        if (tag == BUILTIN) return builtin()
        if (!valid(tag)) return rollback(directory(tag))
        return directory(tag)
    }

    /** 回退与发布共用一把锁，防止覆盖并发更新产生的新版本。 */
    fun rollback(bad: File): File = synchronized(lock) {
        val previous = prefs.getString("previous", null)?.takeIf {
            it.matches(TAG) && it > BUILTIN && directory(it) != bad && valid(it)
        } ?: BUILTIN
        if (directory(version) == bad) {
            prefs.edit().putString("version", previous).remove("previous")
                .putString("status", "新规则不可用，已回退").commit()
        }
        if (previous == BUILTIN) builtin() else directory(previous)
    }

    /** 先将完整暂存目录切换到正式位置，再更新版本指针。 */
    fun publish(tag: String, stage: File) = synchronized(lock) {
        require(tag.matches(TAG) && stage.parentFile == root && stage.name == "rules-staging")
        val current = version
        if (tag <= current) return@synchronized
        for (name in RulePack.files.keys) {
            File(stage, "$name.sha256").writeText(RulePack.hash(File(stage, name)))
        }
        val target = directory(tag)
        if (target.exists()) check(target.deleteRecursively())
        check(stage.renameTo(target))
        check(prefs.edit().putString("previous", current).putString("version", tag)
            .putLong("updated", System.currentTimeMillis()).commit())
    }

    // 核心成功启动后才清理旧目录，后台更新期间保留当前会话使用的版本。
    fun prune(active: File) = synchronized(lock) {
        val keep = setOf(active.name, "routes-$BUILTIN", "routes-$version", "routes-" + prefs.getString("previous", null))
        root.listFiles()?.filter { it.name.matches(Regex("routes-[0-9]{12}")) && it.name !in keep }
            ?.forEach { it.deleteRecursively() }
    }

    companion object {
        const val BUILTIN = "202612112204"
        val TAG = Regex("[0-9]{12}")
        private val lock = Any()
        private val hashes = mapOf(
            "geoip.dat" to "dcae40e0c1f6137ae763b72c8430d0cf4598ca43160e72bed3a20626bd273981",
            "geosite.dat" to "97260ccafb58e2077e62a128f8dad13e93ebd18dc96d59f54822e92818e27ea8"
        )
    }
}
