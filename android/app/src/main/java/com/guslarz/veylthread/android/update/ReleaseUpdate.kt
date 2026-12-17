package com.guslarz.veylthread.android.update

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.security.DigestOutputStream
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

private const val REPOSITORY = "Guslarz/veylthread"
private const val LATEST = "https://api.github.com/repos/$REPOSITORY/releases/latest"
private const val MAX_APK = 128L * 1024 * 1024
private val releaseTag = Regex("""v(0|[1-9][0-9]{0,3})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})""")
private val sha256 = Regex("sha256:[0-9a-f]{64}")
private val downloadHosts = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")

internal fun releaseVersionCode(tag: String): Long? {
    val parts = releaseTag.matchEntire(tag)?.groupValues ?: return null
    val code = parts[1].toLong() * 1_000_000 + parts[2].toLong() * 1_000 + parts[3].toLong() + 1
    return code.takeIf { it <= 2_100_000_000 }
}

internal data class ReleaseUpdate(val version: String, val url: String, val size: Long, val digest: String)

internal fun findUpdate(release: JSONObject, installedCode: Long): ReleaseUpdate? {
    if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null
    val tag = release.optString("tag_name")
    val code = releaseVersionCode(tag) ?: return null
    if (code <= installedCode) return null

    val version = tag.removePrefix("v")
    val name = "veylthread-$version.apk"
    val url = "https://github.com/$REPOSITORY/releases/download/$tag/$name"
    val assets = release.getJSONArray("assets")
    for (index in 0 until assets.length()) {
        val asset = assets.getJSONObject(index)
        if (asset.optString("name") != name || asset.optString("state") != "uploaded") continue
        val size = asset.optLong("size")
        val digest = asset.optString("digest")
        if (asset.optString("browser_download_url") == url && size in 1..MAX_APK && sha256.matches(digest)) {
            return ReleaseUpdate(version, url, size, digest.removePrefix("sha256:"))
        }
    }
    throw IOException("Release $tag has no verified APK")
}

internal fun checkRelease(installedCode: Long): ReleaseUpdate? =
    readGitHub(LATEST) { input ->
        val body = ByteArrayOutputStream()
        copyBounded(input, body, 1024 * 1024)
        findUpdate(JSONObject(body.toString("UTF-8")), installedCode)
    }

internal fun ReleaseUpdate.download(file: File) {
    val hash = MessageDigest.getInstance("SHA-256")
    val length = readGitHub(url) { input ->
        DigestOutputStream(file.outputStream(), hash).use { output -> copyBounded(input, output, size) }
    }
    val actual = hash.digest().joinToString("") { "%02x".format(it) }
    if (length != size || actual != digest) throw IOException("APK size or SHA-256 digest differs from the release")
}

private fun copyBounded(input: InputStream, output: OutputStream, limit: Long): Long {
    val buffer = ByteArray(8192)
    var total = 0L
    while (true) {
        val count = input.read(buffer)
        if (count == -1) return total
        total += count
        if (total > limit) throw IOException("GitHub response exceeds the expected size")
        output.write(buffer, 0, count)
    }
}

private fun <T> readGitHub(address: String, read: (InputStream) -> T): T {
    var url = URL(address)
    repeat(5) {
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            val status = connection.responseCode
            if (status == 200) return connection.inputStream.use(read)
            if (status !in listOf(301, 302, 303, 307, 308)) throw IOException("GitHub returned HTTP $status")
            val location = connection.getHeaderField("Location") ?: throw IOException("GitHub redirect lacks a URL")
            url = URL(url, location)
            if (url.protocol != "https" || url.host !in downloadHosts || url.port != -1 || url.userInfo != null) {
                throw IOException("Unexpected GitHub redirect")
            }
        } finally {
            connection.disconnect()
        }
    }
    throw IOException("Too many GitHub redirects")
}
