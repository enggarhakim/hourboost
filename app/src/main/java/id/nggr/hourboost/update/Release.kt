package id.nggr.hourboost.update

import org.json.JSONException
import org.json.JSONObject

/** A published version of the app on GitHub. */
data class Release(
    val version: String,
    val notes: String,
    val pageUrl: String,
    /** Null when the release has no package attached. */
    val apk: Apk?,
) {
    data class Apk(val name: String, val url: String, val size: Long, val sha256: String?)

    /** The notes as plain lines, because the app does not draw Markdown. */
    fun readableNotes(): List<String> = notes.lines()
        .map { line ->
            line.trim().trimStart('#').removePrefix("- ").removePrefix("* ")
                .replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1")
                .replace("**", "").replace("`", "").trim()
        }
        .filter { line -> line.any { it != '-' } }

    companion object {
        const val PROJECT = "https://github.com/enggarhakim/hourboost"

        /** Reads GitHub's answer. Returns null when it does not describe a release of this project. */
        fun parse(json: String): Release? = try {
            val root = JSONObject(json)
            val assets = root.optJSONArray("assets")
            val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
                .firstOrNull { it.getString("name").matches(PACKAGE_NAME) }
                ?.let {
                    Apk(
                        name = it.getString("name"),
                        url = it.getString("browser_download_url"),
                        size = it.getLong("size"),
                        sha256 = it.optString("digest").substringAfter("sha256:", "").ifEmpty { null },
                    )
                }
                ?.takeIf { it.url.startsWith("$PROJECT/releases/download/") }
            Release(
                version = root.getString("tag_name").removePrefix("v"),
                notes = root.optString("body").trim(),
                pageUrl = root.getString("html_url"),
                apk = apk,
            ).takeIf { it.pageUrl.startsWith("$PROJECT/") }
        } catch (_: JSONException) {
            null
        }

        /** Compares numbers, so that 2.10.0 is newer than 2.9.0. */
        fun isNewer(candidate: String, installed: String): Boolean {
            val a = numbers(candidate)
            val b = numbers(installed)
            for (i in 0 until maxOf(a.size, b.size)) {
                val difference = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
                if (difference != 0) return difference > 0
            }
            return false
        }

        private fun numbers(version: String) =
            version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

        /** The package for users, not the ones for tests such as `HourBoost-v2.0.0-debug.apk`. */
        private val PACKAGE_NAME = Regex("HourBoost-v[0-9.]+\\.apk")
    }
}
