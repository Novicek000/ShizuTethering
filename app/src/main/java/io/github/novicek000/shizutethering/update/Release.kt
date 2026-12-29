package io.github.novicek000.shizutethering.update

import org.json.JSONObject

data class Release(
    val version: String,
    val apkUrl: String,
    val apkSize: Long,
    val sha256: String?,
) {
    companion object {
        /** Reads GitHub's "latest release" answer; null when it has no usable APK. */
        fun parse(json: String): Release? {
            val root = JSONObject(json)
            val version = root.getString("tag_name").removePrefix("v")
            if (versionParts(version) == null) return null
            val assets = root.getJSONArray("assets")
            val apk = (0 until assets.length()).map(assets::getJSONObject)
                .firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
            return Release(
                version = version,
                apkUrl = apk.getString("browser_download_url"),
                apkSize = apk.getLong("size"),
                sha256 = apk.optString("digest").takeIf { it.startsWith("sha256:") }
                    ?.removePrefix("sha256:"),
            )
        }
    }
}

internal fun isNewer(candidate: String, current: String): Boolean {
    val a = versionParts(candidate) ?: return false
    val b = versionParts(current) ?: return false
    return a.zip(b).firstOrNull { (x, y) -> x != y }?.let { (x, y) -> x > y } ?: false
}

private fun versionParts(version: String): List<Int>? =
    version.split(".").map { it.toIntOrNull() ?: return null }.takeIf { it.size == 3 }
