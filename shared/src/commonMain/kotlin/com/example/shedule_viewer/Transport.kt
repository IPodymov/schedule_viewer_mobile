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
    var token: String?
    var savedLogin: String?
}

internal val json = Json { ignoreUnknownKeys = true }

class ScheduleApi(engine: HttpClientEngine, private val session: Session) {
    private val client = HttpClient(engine) {
        followRedirects = false
        install(HttpTimeout) {
            requestTimeoutMillis = 100_000
            socketTimeoutMillis = 95_000
            connectTimeoutMillis = 20_000
        }
    }
    private val renewal = Mutex()
    val signedIn get() = session.token != null || session.savedLogin != null

    fun forget() {
        session.savedLogin = null
        session.token = null
    }

    internal fun rememberLogin(email: String, password: String) {
        session.savedLogin = buildJsonObject {
            put("email", email)
            put("password", password)
        }.toString()
    }

    internal fun profileChanged(email: String, password: String, changedPassword: Boolean) {
        if (session.savedLogin != null) rememberLogin(email, password)
        if (changedPassword) session.token = null
    }

    internal suspend fun request(
        path: String, body: JsonObject? = null, date: String? = null, group: String? = null
    ): String {
        val requiresSession = !path.startsWith("auth/") && path != "news"
        val token = if (requiresSession || path == "auth/logout") session.token else null
        try {
            return send(path, body, date, group, token)
        } catch (error: Problem) {
            if (!requiresSession || error.status != 401) throw error
        }

        // Profile and week are fetched in parallel. Only the first 401 renews the session.
        val renewed = renewal.withLock {
            if (session.token == token) {
                val login = session.savedLogin ?: throw Problem(401)
                send("auth/login", json.parseToJsonElement(login).jsonObject, null, null, null)
            }
            session.token ?: throw Problem(401)
        }
        return send(path, body, date, group, renewed)
    }

    private suspend fun send(
        path: String, body: JsonObject?, date: String?, group: String?, token: String?
    ): String {
        val publicFeed = path == "news"
        val response = try {
            client.request("https://mpu-schedule-viewer.onrender.com/api/$path") {
                if (publicFeed || path == "schedule" || path == "profile" && body == null ||
                    path == "auth/login" || path == "auth/register"
                ) {
                    timeout {
                        requestTimeoutMillis = 9_000
                        socketTimeoutMillis = 9_000
                        connectTimeoutMillis = 5_000
                    }
                }
                method = when {
                    path.startsWith("auth/") -> HttpMethod.Post
                    body != null -> HttpMethod.Patch
                    else -> HttpMethod.Get
                }
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body.toString())
                }
                if (token != null) header(HttpHeaders.Cookie, "schedule_session=$token")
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
        if (!response.status.isSuccess()) throw Problem(response.status.value)
        if (publicFeed) return response.bodyAsText()
        val cookie = response.headers.getAll(HttpHeaders.SetCookie)
            ?.firstOrNull { it.startsWith("schedule_session=") }
        val value = cookie?.substringBefore(';')?.substringAfter('=')?.trim('"')?.ifBlank { null }
        if (path == "auth/login" || path == "auth/register") {
            session.token = value ?: throw Problem(401)
        } else if (cookie != null && session.token == token) {
            session.token = value
        }
        return response.bodyAsText()
    }
}

@Serializable
internal data class ProfileDto(
    val email: String, @SerialName("first_name") val first: String,
    @SerialName("last_name") val last: String, @SerialName("middle_name") val middle: String,
    @SerialName("group_number") val group: String, val role: String
) {
    fun domain() = Profile(email, first, last, middle, group, role == "teacher")
}

@Serializable internal data class GroupsDto(val groups: List<GroupDto>)
@Serializable internal data class GroupDto(val group: String)
@Serializable internal data class WeekDto(val freshness: String, val days: List<DayDto>)
@Serializable internal data class DayDto(val lessons: List<LessonDto>, val date: String? = null)
@Serializable internal data class LessonDto(
    val date: String, val start: String, val end: String, val subject: String,
    val teachers: List<String>, val room: String, val group: String, val subgroup: Int?,
    @SerialName("source_url") val source: String
) {
    fun domain() = Lesson(
        kotlinx.datetime.LocalDate.parse(date), time(start), time(end),
        subject, teachers, room, group, subgroup, source
    )
    private fun time(value: String) = kotlinx.datetime.LocalTime.parse(value.padStart(5, '0'))
}
@Serializable internal data class NewsDto(val items: List<ArticleDto>)
@Serializable internal data class ArticleDto(
    val title: String, @SerialName("published_on") val date: String,
    @SerialName("image_url") val image: String?, val text: String, val url: String
)
