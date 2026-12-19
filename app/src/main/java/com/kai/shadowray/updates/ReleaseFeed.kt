package com.kai.shadowray.updates

import com.google.gson.JsonParser
import java.net.URL

/** 只接受项目发布的三段版本号和常用预发布标记，正式版高于同号测试版。 */
internal data class Version(
    val major: Int, val minor: Int, val patch: Int, val stage: Int, val build: Int
) : Comparable<Version> {
    override fun compareTo(other: Version) = compareValuesBy(this, other,
        Version::major, Version::minor, Version::patch, Version::stage, Version::build)

    companion object {
        private val pattern = Regex("""(\d{1,8})\.(\d{1,8})\.(\d{1,8})(?:-(alpha|beta|rc)(?:\.?([0-9]{1,8}))?)?""")
        fun parse(name: String): Version? {
            val parts = pattern.matchEntire(name.removePrefix("v"))?.groupValues ?: return null
            return Version(parts[1].toInt(), parts[2].toInt(), parts[3].toInt(),
                listOf("alpha", "beta", "rc", "").indexOf(parts[4]), parts[5].toIntOrNull() ?: 0)
        }
    }
}

internal data class Release(val tag: String, val notes: String, val size: Long, val sha: String, val preview: Boolean) {
    val version get() = tag.removePrefix("v")
    val url get() = "${ReleaseFeed.HISTORY}/download/$tag/ShadowRay-$version.apk"
    val valid get() = Version.parse(tag) != null && size in 1..512L * 1024 * 1024 &&
        sha.matches(Regex("[0-9a-f]{64}"))
    fun newerThan(current: String) = valid && Version.parse(tag)!! > requireNotNull(Version.parse(current))
}

internal object ReleaseFeed {
    private const val REPO = "PHITIM/ShadowRay"
    const val HISTORY = "https://github.com/$REPO/releases"
    const val API = "https://api.github.com/repos/$REPO/releases?per_page=30"

    /** 日志仅展示纯文本，不加载远端图片或执行 Markdown 里的链接。 */
    fun plainNotes(notes: String): String = notes
        .replace(Regex("""!?\[([^\]\n]*)]\([^\n)]*\)"""), "$1")
        .replace("**", "").replace("\u0060", "")
        .replace(Regex("""(?m)^#{1,6} +"""), "")
        .replace(Regex("""(?m)^[-*] """), "• ")
        .trim()

    /** 以 GitHub 的资产摘要为准，忽略草稿、无摘要和非通用安装包。 */
    fun latest(json: String, beta: Boolean): Release {
        val entries = JsonParser.parseString(json).asJsonArray
        return entries.mapNotNull { element ->
            val item = element.asJsonObject
            if (item["draft"].asBoolean) return@mapNotNull null
            val tag = item["tag_name"].asString
            if (Version.parse(tag) == null) return@mapNotNull null
            val preview = item["prerelease"].asBoolean || '-' in tag
            if (!beta && preview) return@mapNotNull null
            val name = "ShadowRay-${tag.removePrefix("v")}.apk"
            val asset = item["assets"].asJsonArray.map { it.asJsonObject }
                .singleOrNull { it["name"].asString == name && it["state"].asString == "uploaded" }
                ?: return@mapNotNull null
            val digest = asset["digest"]?.takeUnless { it.isJsonNull }?.asString ?: return@mapNotNull null
            if (!digest.startsWith("sha256:")) return@mapNotNull null
            val notes = item["body"]?.takeUnless { it.isJsonNull }?.asString.orEmpty()
            Release(tag, notes.take(6000), asset["size"].asLong, digest.removePrefix("sha256:"), preview)
                .takeIf { it.valid }
        }.maxByOrNull { Version.parse(it.tag)!! } ?: error("没有可验证的发行版")
    }

    /** 下载地址由固定仓库和版本生成，重定向也只允许 GitHub 的 HTTPS 文件服务。 */
    fun allowed(url: URL) = url.protocol == "https" && url.userInfo == null && url.port in setOf(-1, 443) &&
        url.host in setOf("api.github.com", "github.com", "release-assets.githubusercontent.com",
            "objects.githubusercontent.com", "github-releases.githubusercontent.com")
}
