package com.example.shedule_viewer

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive

interface Session {
    val token: String?
    val refreshToken: String?

    fun replace(
        token: String?,
        refreshToken: String?,
    )
}

internal val json = Json { ignoreUnknownKeys = true }

class ScheduleApi(
    engine: HttpClientEngine,
    private val session: Session,
) {
    private val client =
        HttpClient(engine) {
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
        path: String,
        body: JsonObject? = null,
        date: String? = null,
        group: String? = null,
    ): String {
        if (path == "auth/logout") {
            return renewal.withLock {
                send(path, token = session.token, refresh = session.refreshToken).bodyAsText()
            }
        }
        if (path == "auth/login" || path == "auth/register") {
            val response = send(path, body)
            val profile = response.bodyAsText()
            saveCookies(response, body?.get("remember_me")?.jsonPrimitive?.boolean == true)
            return profile
        }
        val token = session.token
        try {
            return send(path, body, date, group, token).bodyAsText()
        } catch (error: Problem) {
            if (error.status != 401) throw error
        }

        // A concurrent profile or week request may already have rotated both cookies.
        val renewed =
            renewal.withLock {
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

    private fun saveCookies(
        response: HttpResponse,
        persistent: Boolean,
    ) {
        val cookies = response.headers.getAll(HttpHeaders.SetCookie).orEmpty()

        fun value(name: String) =
            cookies
                .firstOrNull { it.startsWith("$name=") }
                ?.substringBefore(';')
                ?.substringAfter('=')
                ?.trim('"')
                ?.ifBlank { null }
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
        path: String,
        body: JsonObject? = null,
        date: String? = null,
        group: String? = null,
        token: String? = null,
        refresh: String? = null,
        etag: String? = null,
    ): HttpResponse {
        val response =
            try {
                client.request("https://mpu-schedule-viewer.onrender.com/api/$path") {
                    method =
                        when {
                            path.startsWith("auth/") -> HttpMethod.Post
                            body != null -> HttpMethod.Patch
                            else -> HttpMethod.Get
                        }
                    if (body != null) {
                        contentType(ContentType.Application.Json)
                        setBody(body.toString())
                    }
                    val cookies =
                        listOfNotNull(
                            token?.let { "schedule_session=$it" },
                            refresh?.let { "schedule_refresh=$it" },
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
