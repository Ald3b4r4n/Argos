package io.github.ald3b4r4n.argos.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

/** Versão semântica MAJOR.MINOR.PATCH, tolerante a prefixo "v" e sufixos como "-debug". */
data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int =
        compareValuesBy(this, other, SemVer::major, SemVer::minor, SemVer::patch)

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        fun parse(raw: String?): SemVer? {
            val core = raw?.trim()?.removePrefix("v")?.removePrefix("V")
                ?.substringBefore('-')?.substringBefore('+') ?: return null
            val parts = core.split('.').map { it.toIntOrNull() ?: return null }
            if (parts.isEmpty() || parts.size > 3) return null
            return SemVer(parts[0], parts.getOrElse(1) { 0 }, parts.getOrElse(2) { 0 })
        }
    }
}

data class ReleaseAsset(val name: String, val url: String, val size: Long)

data class ReleaseInfo(
    val version: SemVer,
    val tag: String,
    val pageUrl: String,
    val notes: String,
    val assets: List<ReleaseAsset>,
) {
    fun asset(predicate: (String) -> Boolean): ReleaseAsset? =
        assets.firstOrNull { predicate(it.name.lowercase()) }

    fun pickWindowsMsi(): ReleaseAsset? =
        asset { it.endsWith("-windows-x64.msi") } ?: asset { it.endsWith(".msi") }

    fun pickAndroidApk(): ReleaseAsset? =
        asset { it.endsWith("-android.apk") } ?: asset { it.endsWith(".apk") }

    fun sha256AssetFor(assetName: String): ReleaseAsset? =
        asset { it == "${assetName.lowercase()}.sha256" }

    fun checksumsAsset(): ReleaseAsset? =
        asset { it == "sha256sums.txt" || it == "sha256sums" }
}

/**
 * Cliente de releases do GitHub compartilhado entre Windows e Android.
 * Sem dependências externas: usa HttpURLConnection e parser JSON próprio.
 */
class ReleaseClient(
    val repo: String = DEFAULT_REPO,
    private val userAgent: String = "Argos-Updater",
    private val latestUrlOverride: String? = null,
) {
    fun latest(): ReleaseInfo? {
        val url = latestUrlOverride?.takeIf { it.isNotBlank() }
            ?: "https://api.github.com/repos/$repo/releases/latest"
        val conn = open(url)
        try {
            if (conn.responseCode == 404) return null
            if (conn.responseCode !in 200..299) {
                throw IOException(
                    if (conn.responseCode == 403 || conn.responseCode == 429) {
                        "GitHub limitou as consultas; tente mais tarde"
                    } else {
                        "HTTP ${conn.responseCode}"
                    },
                )
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseReleaseJson(body)
        } finally {
            conn.disconnect()
        }
    }

    fun fetchBytes(url: String): ByteArray {
        val conn = open(url)
        try {
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            return conn.inputStream.use { input ->
                ByteArrayOutputStream().also { input.copyTo(it) }.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }

    fun fetchText(url: String): String = String(fetchBytes(url), Charsets.UTF_8)

    fun download(
        asset: ReleaseAsset,
        target: File,
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ) {
        target.parentFile?.mkdirs()
        val conn = open(asset.url)
        try {
            if (conn.responseCode !in 200..299) throw IOException("Falha no download (HTTP ${conn.responseCode})")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: asset.size
            var done = 0L
            var lastNotify = 0L
            conn.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        if (isCancelled()) throw InterruptedException("Cancelado")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.nanoTime()
                        if (now - lastNotify > 150_000_000L) {
                            lastNotify = now
                            onProgress(done, total)
                        }
                    }
                }
            }
            onProgress(done, total)
        } finally {
            conn.disconnect()
        }
    }

    fun expectedSha256(release: ReleaseInfo, assetName: String): String? {
        release.sha256AssetFor(assetName)?.let { a ->
            return parseSingleSha256(fetchText(a.url))
        }
        release.checksumsAsset()?.let { sums ->
            return parseSumsLine(fetchText(sums.url), assetName)
        }
        return null
    }

    private fun open(url: String): HttpURLConnection =
        (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty(
                "Accept",
                if (url.startsWith("https://api.github.com/")) "application/vnd.github+json" else "*/*",
            )
        }

    internal fun parseReleaseJson(json: String): ReleaseInfo? {
        val root = MinimalJson.parse(json) as? Map<*, *> ?: return null
        if (root["draft"] == true || root["prerelease"] == true) return null
        val tag = root["tag_name"] as? String ?: return null
        val version = SemVer.parse(tag) ?: return null
        val rawAssets = (root["assets"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
        val assets = rawAssets.mapNotNull { a ->
            val name = a["name"] as? String ?: return@mapNotNull null
            val url = a["browser_download_url"] as? String ?: return@mapNotNull null
            val size = (a["size"] as? Number)?.toLong() ?: 0L
            ReleaseAsset(name, url, size)
        }
        return ReleaseInfo(
            version = version,
            tag = tag,
            pageUrl = (root["html_url"] as? String) ?: "https://github.com/$repo/releases/latest",
            notes = (root["body"] as? String)?.trim().orEmpty(),
            assets = assets,
        )
    }

    companion object {
        const val DEFAULT_REPO = "Ald3b4r4n/Argos"
        private val SHA256_REGEX = Regex("[0-9a-f]{64}")

        fun parseSingleSha256(text: String): String? =
            text.trim().split(Regex("\\s+")).firstOrNull()?.lowercase()?.takeIf { SHA256_REGEX.matches(it) }

        fun parseSumsLine(text: String, fileName: String): String? =
            text.lineSequence()
                .map { it.trim().split(Regex("\\s+"), limit = 2) }
                .firstOrNull { it.size == 2 && it[1].trimStart('*').equals(fileName, ignoreCase = true) }
                ?.first()?.lowercase()?.takeIf { SHA256_REGEX.matches(it) }

        fun sha256Hex(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/** Parser JSON mínimo e seguro para respostas da API do GitHub. */
object MinimalJson {
    fun parse(text: String): Any? = Parser(text).run {
        val v = value()
        ws()
        if (i != s.length) err()
        v
    }

    private class Parser(val s: String) {
        var i = 0
        fun err(): Nothing = throw IOException("JSON inválido na posição $i")
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }

        fun value(): Any? {
            ws()
            if (i >= s.length) err()
            return when (s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> num()
            }
        }

        fun lit(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) err()
            i += word.length
            return v
        }

        fun obj(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            i++; ws()
            if (s.getOrNull(i) == '}') { i++; return m }
            while (true) {
                ws()
                if (s.getOrNull(i) != '"') err()
                val k = str()
                ws()
                if (s.getOrNull(i) != ':') err()
                i++
                m[k] = value()
                ws()
                when (s.getOrNull(i)) {
                    ',' -> i++
                    '}' -> { i++; return m }
                    else -> err()
                }
            }
        }

        fun arr(): List<Any?> {
            val list = ArrayList<Any?>()
            i++; ws()
            if (s.getOrNull(i) == ']') { i++; return list }
            while (true) {
                list += value()
                ws()
                when (s.getOrNull(i)) {
                    ',' -> i++
                    ']' -> { i++; return list }
                    else -> err()
                }
            }
        }

        fun str(): String {
            val sb = StringBuilder()
            i++
            while (true) {
                if (i >= s.length) err()
                when (val c = s[i++]) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) err()
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) err()
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> err()
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        fun num(): Number {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val t = s.substring(start, i)
            if (t.isEmpty()) err()
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: err()
        }
    }
}
