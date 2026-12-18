package com.example.shedule_viewer

import io.ktor.client.engine.mock.*
import io.ktor.content.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.*
import kotlin.test.*

private class Memory : Session, Cache {
    override var token: String? = null
    override var savedLogin: String? = null
    val entries = mutableMapOf<String, Entry>()
    override fun get(key: String) = entries[key]
    override fun put(key: String, entry: Entry) { entries[key] = entry }
    override fun clearPrivate() { entries.keys.retainAll(setOf("news")) }
}

class RepositoryTest {
    private val store = Memory()
    private val monday = LocalDate(2026, 12, 14)

    @Test fun loginCookieAndUnauthorized() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/auth/login" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    respond("", HttpStatusCode.NoContent,
                        headersOf(HttpHeaders.SetCookie, "schedule_session=test; Path=/api; HttpOnly"))
                }
                else -> {
                    assertEquals("schedule_session=test", request.headers[HttpHeaders.Cookie])
                    respond("", HttpStatusCode.Unauthorized)
                }
            }
        }
        val repo = RemoteRepository(ScheduleApi(engine, store), store)
        repo.login("student@example.org", "test")
        assertTrue(repo.signedIn)
        assertEquals(401, assertFailsWith<Problem> { repo.profile() }.status)
        assertFalse(repo.signedIn)
    }

    @Test fun rememberedLoginRenewsOnceAfterRestartAndLogoutClearsSecrets() = runTest {
        var logins = 0
        fun repository() = RemoteRepository(ScheduleApi(MockEngine { request ->
            when {
                request.url.encodedPath == "/api/auth/login" -> {
                    assertNull(request.headers[HttpHeaders.Cookie])
                    logins++
                    respond("", HttpStatusCode.NoContent,
                        headersOf(HttpHeaders.SetCookie, "schedule_session=token$logins; Path=/api"))
                }
                request.url.encodedPath == "/api/auth/logout" -> respond("", HttpStatusCode.NoContent)
                request.headers[HttpHeaders.Cookie] == "schedule_session=token2" ->
                    respond("""{"days":[],"freshness":"fresh"}""")
                else -> {
                    delay(10)
                    respond("", HttpStatusCode.Unauthorized)
                }
            }
        }, store), store)
        repository().login("student@example.org", "test", remember = true)
        val restored = repository()
        val first = async { restored.week(monday, null) }
        val second = async { restored.week(monday.shift(7), null) }
        assertEquals("fresh", first.await().freshness)
        assertEquals("fresh", second.await().freshness)
        assertEquals(2, logins)
        restored.logout()
        assertNull(store.savedLogin)
        assertFalse(repository().signedIn)
    }

    @Test fun offlineLogoutCannotRestoreAccount() = runTest {
        store.token = "session"
        store.savedLogin = "saved"
        store.put("profile", Entry("profile", 1))
        val repo = RemoteRepository(ScheduleApi(MockEngine { error("Offline") }, store), store)
        assertFailsWith<Problem> { repo.logout() }
        assertFalse(repo.signedIn)
        assertNull(store.savedLogin)
        assertNull(store.get("profile"))
    }

    @Test fun rejectedSavedPasswordDoesNotLoop() = runTest {
        store.token = "expired"
        store.savedLogin = """{"email":"student@example.org","password":"old"}"""
        var requests = 0
        val repo = RemoteRepository(ScheduleApi(MockEngine {
            requests++
            respond("", HttpStatusCode.Unauthorized)
        }, store), store)
        assertEquals(401, assertFailsWith<Problem> { repo.profile() }.status)
        assertEquals(2, requests)
        assertFalse(repo.signedIn)
    }

    @Test fun offlineCacheIsScopedToWeekAndGroup() = runTest {
        var online = true
        val engine = MockEngine { request ->
            if (!online) throw IllegalStateException("Нет сети")
            assertEquals(monday.toString(), request.url.parameters["date"])
            assertNull(request.url.parameters["group"])
            respond("""{"days":[],"freshness":"cached"}""")
        }
        val repo = RemoteRepository(ScheduleApi(engine, store), store)
        val data = repo.week(monday, null)
        assertEquals(data.saved, repo.cachedWeek(monday.shift(4), null)?.saved)
        assertNull(repo.cachedWeek(monday.shift(7), null))
        assertNull(repo.cachedWeek(monday, "A"))
        online = false
        val offline = repo.week(monday.shift(4), null)
        assertEquals(data.saved, offline.saved)
        assertEquals("offline", offline.freshness)
        assertFailsWith<Problem> { repo.week(monday.shift(7), null) }
        assertFailsWith<Problem> { repo.week(monday, "A") }
        repo.clear()
        assertTrue(store.entries.isEmpty())
    }

    @Test fun distinguishesEmptyDayFromMissingDateEvenInCache() = runTest {
        val repo = RemoteRepository(ScheduleApi(MockEngine {
            respond("""{"days":[{"date":"2026-12-14","lessons":[]}],"freshness":"fresh"}""")
        }, store), store)
        val result = repo.week(monday, null)
        assertTrue(result.data.isEmpty())
        assertEquals(setOf(monday), result.coveredDays)
        assertEquals(result.coveredDays, repo.cachedWeek(monday, null)?.coveredDays)
    }

    @Test fun backgroundNewsCannotChangeSession() = runTest {
        store.token = "private"
        val repo = RemoteRepository(ScheduleApi(MockEngine { request ->
            assertNull(request.headers[HttpHeaders.Cookie])
            respond("", HttpStatusCode.Unauthorized)
        }, store), store)
        assertEquals(401, assertFailsWith<Problem> { repo.news() }.status)
        assertEquals("private", store.token)
    }

    @Test fun publicNewsSurviveLogoutAndOutage() = runTest {
        var status = HttpStatusCode.OK
        val repo = RemoteRepository(ScheduleApi(MockEngine {
            respond("""{"items":[]}""", status)
        }, store), store)
        val snapshot = repo.news()
        repo.logout()
        assertEquals(snapshot.copy(freshness = "local"), repo.cachedNews())
        status = HttpStatusCode.ServiceUnavailable
        assertEquals(503, repo.news().failure)
        status = HttpStatusCode.Forbidden
        assertEquals(403, assertFailsWith<Problem> { repo.news() }.status)
    }

    @Test fun partialProfileUpdateSendsOnlyProvidedFields() = runTest {
        var patchBody: String? = null
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/profile" -> {
                    if (request.method == HttpMethod.Patch) {
                        patchBody = (request.body as TextContent).text
                    }
                    respond("""{
                        "email": "student@example.org",
                        "first_name": "Иван",
                        "last_name": "Иванов",
                        "middle_name": "Сергеевич",
                        "group_number": "123-45",
                        "role": "student"
                    }""", HttpStatusCode.OK)
                }
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val repo = RemoteRepository(ScheduleApi(engine, store), store)
        repo.update(Fields(email = "", first = "", last = "", middle = "Сергеевич"), "password123", null)
        assertNotNull(patchBody)
        val jsonMap = json.parseToJsonElement(patchBody).jsonObject
        assertEquals("Сергеевич", jsonMap["middle_name"]?.jsonPrimitive?.content)
        assertEquals("password123", jsonMap["current_password"]?.jsonPrimitive?.content)
        assertNull(jsonMap["email"])
        assertNull(jsonMap["first_name"])
        assertNull(jsonMap["last_name"])
        assertNull(jsonMap["new_password"])

        val profile = repo.profile().data
        assertEquals("Сергеевич", profile.middle)
    }
}
