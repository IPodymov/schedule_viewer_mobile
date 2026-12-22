package com.example.shedule_viewer

import io.ktor.client.*
import io.ktor.client.engine.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.*
import kotlinx.serialization.json.*

interface Session {
    val token: String?
    val refreshToken: String?
    fun replace(token: String?, refreshToken: String?)
}

internal val json = Json { ignoreUnknownKeys = true }

class ScheduleApi(engine: HttpClientEngine, private val session: Session) {
    private val client = HttpClient(engine) {
        followRedirects = false
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            socketTimeoutMillis = 15_000
            connectTimeoutMillis = 7_000
        }
    }
    private val renewal = Mutex()
    val signedIn get() = session.token != null || session.refreshToken != null

    fun forget() = session.replace(null, null)

    internal suspend fun request(
        path: String, body: JsonObject? = null, date: String? = null, group: String? = null
    ): String {
        if (path == "auth/logout") {
            return renewal.withLock {
                send(path, token = session.token, refresh = session.refreshToken).bodyAsText()
            }
        }
        if (path == "auth/login" || path == "auth/register") {
            val response = send(path, body)
            saveCookies(response, body?.get("remember_me")?.jsonPrimitive?.boolean == true)
            return response.bodyAsText()
        }
        val token = session.token
        try {
            return send(path, body, date, group, token).bodyAsText()
        } catch (error: Problem) {
            if (error.status != 401) throw error
        }

        // A concurrent profile or week request may already have rotated both cookies.
        val renewed = renewal.withLock {
            if (session.token == token) {
                val refresh = session.refreshToken ?: throw Problem(401)
                try {
                    val response = send("auth/refresh", refresh = refresh)
                    if (response.status != HttpStatusCode.NoContent) throw Problem(502)
                    saveCookies(response, true)
                } catch (error: Problem) {
                    if (error.status == 401) forget()
                    throw error
                }
            }
            session.token ?: throw Problem(401)
        }
        return send(path, body, date, group, renewed).bodyAsText()
    }

    private fun saveCookies(response: HttpResponse, persistent: Boolean) {
        val cookies = response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
        fun value(name: String) = cookies.firstOrNull { it.startsWith("$name=") }
            ?.substringBefore(';')?.substringAfter('=')?.trim('"')?.ifBlank { null }
        val token = value("schedule_session") ?: throw Problem(502)
        val refresh = value("schedule_refresh")
        if (persistent && refresh == null) throw Problem(502)
        session.replace(token, refresh)
    }

    internal suspend fun news(etag: String?): Pair<String?, String?> {
        val response = send("news", etag = etag)
        if (response.status == HttpStatusCode.NotModified) return null to etag
        return response.bodyAsText() to response.headers[HttpHeaders.ETag]
    }

    private suspend fun send(
        path: String, body: JsonObject? = null, date: String? = null, group: String? = null,
        token: String? = null, refresh: String? = null, etag: String? = null
    ): HttpResponse {
        val response = try {
            client.request("https://mpu-schedule-viewer.onrender.com/api/$path") {
                method = when {
                    path.startsWith("auth/") -> HttpMethod.Post
                    body != null -> HttpMethod.Patch
                    else -> HttpMethod.Get
                }
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body.toString())
                }
                val cookies = listOfNotNull(
                    token?.let { "schedule_session=$it" },
                    refresh?.let { "schedule_refresh=$it" }
                )
                if (cookies.isNotEmpty()) header(HttpHeaders.Cookie, cookies.joinToString("; "))
                // Render weakens the API's strong ETag. The origin compares it literally.
                if (etag != null) header(HttpHeaders.IfNoneMatch, etag.removePrefix("W/"))
                parameter("date", date)
                parameter("group", group)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: HttpRequestTimeoutException) {
            throw Problem(408)
        } catch (_: io.ktor.client.network.sockets.SocketTimeoutException) {
            throw Problem(408)
        } catch (_: Exception) {
            throw Problem(0)
        }
        if (etag != null && response.status == HttpStatusCode.NotModified) return response
        if (!response.status.isSuccess()) throw Problem(response.status.value)
        return response
    }
}

@Serializable
internal data class ProfileDto(
    val email: String, @SerialName("first_name") val first: String,
    @SerialName("last_name") val last: String, @SerialName("middle_name") val middle: String,
    @SerialName("group_number") val group: String, val role: String
) {
    fun domain() = Profile(
        email, first, last, middle, group,
        teacher = role.equals("teacher", ignoreCase = true),
        admin = role.equals("admin", ignoreCase = true) || role.equals("administrator", ignoreCase = true)
    )
}

@Serializable internal data class GroupsDto(val groups: List<GroupDto>)
@Serializable internal data class GroupDto(val group: String, @SerialName("suggested_date") val suggestedDate: String)
@Serializable internal data class WeekDto(val freshness: String, val days: List<DayDto>)
@Serializable internal data class DayDto(val lessons: List<LessonDto>, val date: String? = null)
@Serializable internal data class LessonDto(
    val date: String, val start: String?, val end: String?, val subject: String,
    val teachers: List<String>, val room: String?, val group: String, val subgroup: Int?,
    @SerialName("source_url") val source: String
) {
    fun domain() = Lesson(
        kotlinx.datetime.LocalDate.parse(date), time(start), time(end),
        subject, teachers, room.orEmpty(), group, subgroup, source
    )
    private fun time(value: String?) = value?.trim()?.let {
        val normalized = if (it.indexOf(':') == 1) "0$it" else it
        runCatching { kotlinx.datetime.LocalTime.parse(normalized) }.getOrNull()
    }
}
@Serializable internal data class NewsDto(val items: List<ArticleDto>)
@Serializable internal data class ArticleDto(
    val title: String, @SerialName("published_on") val date: String,
    @SerialName("image_url") val image: String?, val text: String, val url: String
)
