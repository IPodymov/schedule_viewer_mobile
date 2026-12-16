package com.example.shedule_viewer.update

import kotlinx.serialization.json.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val REPO = "IPodymov/schedule_viewer_mobile"
private const val MAX_SIZE = 200L * 1024 * 1024

internal data class Release(val version: String, val url: String, val size: Long, val sha256: String)

private fun parts(version: String): List<Int> {
    require(version.matches(Regex("""[0-9]+\.[0-9]+(\.[0-9]+)?""")))
    return (version.split('.').map { it.toInt() } + 0).take(3)
}

internal fun latestRelease(payload: String, installed: String): Release? {
    val json = Json.parseToJsonElement(payload).jsonObject
    if (json.getValue("draft").jsonPrimitive.boolean || json.getValue("prerelease").jsonPrimitive.boolean) return null
    val tag = json.getValue("tag_name").jsonPrimitive.content
    val version = tag.removePrefix("v")
    val next = parts(version)
    val current = parts(installed)
    val difference = next.indices.firstOrNull { next[it] != current[it] } ?: return null
    if (next[difference] < current[difference]) return null

    val apks = json.getValue("assets").jsonArray.map { it.jsonObject }
        .filter { it.getValue("name").jsonPrimitive.content.endsWith(".apk") }
    val apk = apks.singleOrNull { it["name"]?.jsonPrimitive?.content == "androidApp-release.apk" }
        ?: apks.single()
    val url = apk.getValue("browser_download_url").jsonPrimitive.content
    val size = apk.getValue("size").jsonPrimitive.long
    val digest = apk.getValue("digest").jsonPrimitive.content
    require(url.startsWith("https://github.com/$REPO/releases/download/$tag/"))
    require(size in 1..MAX_SIZE && digest.matches(Regex("sha256:[a-f0-9]{64}")))
    return Release(version, url, size, digest.substringAfter(':'))
}

private fun <T> request(url: String, read: (HttpURLConnection) -> T): T {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 8_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("User-Agent", "ScheduleViewer-Android")
        check(connection.responseCode == 200 && connection.url.protocol == "https")
        return read(connection)
    } finally {
        connection.disconnect()
    }
}

internal fun checkRelease(installed: String) =
    request("https://api.github.com/repos/$REPO/releases/latest") {
        latestRelease(it.inputStream.bufferedReader().use { reader -> reader.readText() }, installed)
    }

internal fun Release.download(file: File, progress: (Int) -> Unit) = request(url) { connection ->
    val digest = MessageDigest.getInstance("SHA-256")
    var written = 0L
    var percent = -1
    connection.inputStream.use { input ->
        file.outputStream().buffered().use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                written += count
                check(written <= size)
                digest.update(buffer, 0, count)
                output.write(buffer, 0, count)
                val value = (100 * written / size).toInt()
                if (value != percent) {
                    percent = value
                    progress(value)
                }
            }
        }
    }
    check(written == size && digest.digest().toHexString() == sha256)
}
