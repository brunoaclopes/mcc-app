package mcc.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/**
 * Is there a newer machine app? Asks GitHub for the latest release. The release tag (v0.13.0) names the release as a
 * whole, not the machine app, whose own version (1.9.0, BuildConfig.VERSION_NAME) is in the asset name
 * `mcc-machine-<version>.apk` and the release title `… · machine <version>` (docs/RELEASING.md). Comparing that with
 * the installed version is exact: a release that changed only the phone app or the server is no news here, and a
 * build date would be (rebuilds, test releases, local builds). Only reads; never downloads or installs anything.
 */
object Updates {
    const val LATEST = "https://api.github.com/repos/brunoaclopes/mcc-app/releases/latest"

    data class Release(val tag: String, val machineVersion: String, val url: String) {
        /** For the cache in the app's preferences. */
        fun encode() = "$tag|$machineVersion|$url"
        companion object {
            fun decode(s: String?): Release? = s?.split('|')?.takeIf { it.size == 3 && it.all(String::isNotEmpty) }?.let { (t, v, u) -> Release(t, v, u) }
        }
    }

    private val ASSET = Regex("""^mcc-machine-(\d+(?:\.\d+)*(?:-[\w.]+)?)\.apk$""")
    private val TITLE = Regex("""\bmachine (\d+(?:\.\d+)*)\b""")

    /** The machine app's version in a GitHub release JSON; null for a draft or pre-release, or one without it. */
    fun parse(json: String): Release? = runCatching {
        val o = Json.parseToJsonElement(json).jsonObject
        if (o["draft"]?.jsonPrimitive?.content == "true" || o["prerelease"]?.jsonPrimitive?.content == "true") return null
        val tag = o["tag_name"]!!.jsonPrimitive.content
        val assets = o["assets"]?.jsonArray.orEmpty().mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.content }
        val v = assets.firstNotNullOfOrNull { ASSET.find(it)?.groupValues?.get(1) }
            ?: o["name"]?.jsonPrimitive?.content?.let { TITLE.find(it)?.groupValues?.get(1) } ?: return null
        val url = o["html_url"]?.jsonPrimitive?.content ?: "https://github.com/brunoaclopes/mcc-app/releases/tag/$tag"
        Release(tag, v, url)
    }.getOrNull()

    /**
     * Semantic-version order: numbers part by part (1.10.0 > 1.9.0), then a version with a suffix ("-test.1", a test
     * release) before the same version without one, so a test build is offered the final release.
     */
    fun compare(a: String, b: String): Int {
        fun split(v: String) = v.trim().removePrefix("v").split('-', limit = 2).let { it[0] to it.getOrNull(1) }
        val (na, sa) = split(a); val (nb, sb) = split(b)
        val pa = na.split('.').map { it.toIntOrNull() ?: 0 }; val pb = nb.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = (pa.getOrElse(i) { 0 }).compareTo(pb.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return when {
            sa == sb -> 0
            sa == null -> 1
            sb == null -> -1
            else -> sa.compareTo(sb)
        }
    }

    /** The release when it carries a newer machine app than [installed], else null. */
    fun newer(installed: String, r: Release?): Release? = r?.takeIf { compare(it.machineVersion, installed) > 0 }

    /** Asks GitHub (call off the UI thread). Null when it can't be reached or the answer has no machine app. */
    fun fetch(address: String = LATEST): Release? = try {
        val c = URL(address).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000; c.readTimeout = 8_000
        c.setRequestProperty("User-Agent", "mcc-app")
        c.setRequestProperty("Accept", "application/vnd.github+json")
        val body = if (c.responseCode == 200) c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } else null
        c.disconnect()
        body?.let(::parse)
    } catch (_: Exception) { null }
}
