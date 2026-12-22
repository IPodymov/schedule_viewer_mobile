package com.example.shedule_viewer.platform

import android.content.Context
import com.example.shedule_viewer.presentation.BELL_SOURCE
import com.example.shedule_viewer.presentation.BellSchedule
import com.example.shedule_viewer.presentation.parseBells
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class BellStore(private val context: Context) {
    private val cache by lazy { context.getSharedPreferences("bells", Context.MODE_PRIVATE) }

    internal suspend fun sync(publish: (BellSchedule) -> Unit) {
        val cached = cache.getString("text", null)?.let { runCatching { parseBells(it) }.getOrNull() }
        if (cached != null) {
            publish(cached)
            if (System.currentTimeMillis() - cache.getLong("checked", 0) in 0L until 24 * 60 * 60_000L) return
        }
        try {
            val pdf = download()
            currentCoroutineContext().ensureActive()
            PDFBoxResourceLoader.init(context)
            val text = PDDocument.load(pdf).use { document ->
                require(document.numberOfPages in 1..3)
                PDFTextStripper().getText(document)
            }
            val schedule = parseBells(text)
            currentCoroutineContext().ensureActive()
            cache.edit().putString("text", text).putLong("checked", System.currentTimeMillis()).apply()
            publish(schedule)
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            // Keep the last validated copy if the site is down or the PDF layout changes.
        }
    }

    private fun download(): ByteArray {
        val connection = URL(BELL_SOURCE).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 10_000
            connection.instanceFollowRedirects = false
            require(connection.responseCode == 200)
            return connection.inputStream.buffered().use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= 2 * 1024 * 1024)
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }
}
