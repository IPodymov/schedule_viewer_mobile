package com.example.shedule_viewer

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.content.TextContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class Memory :
    Session,
    Cache {
    override var token: String? = null
    override var refreshToken: String? = null

    override fun replace(
        token: String?,
        refreshToken: String?,
    ) {
        this.token = token
        this.refreshToken = refreshToken
    }

    val entries = mutableMapOf<String, Entry>()

    override fun get(key: String) = entries[key]

    override fun put(
        key: String,
        entry: Entry,
    ) {
        entries[key] = entry
    }

    override fun clearPrivate() {
        entries.keys.retainAll(setOf("news"))
    }
}

class RepositoryTest {
    private val store = Memory()

    private fun mockRepository(handler: MockRequestHandler) =
        RemoteRepository(ScheduleApi(MockEngine(handler), store), store)

    private val profile = """{"email":"student@example.org","first_name":"Иван","last_name":"Иванов",
        "middle_name":"","group_number":"123-45","role":"student"}"""

    private fun cookies(index: Int) =
        headersOf(
            HttpHeaders.SetCookie,
            listOf(
                "schedule_session=token$index; Path=/api; HttpOnly",
                "schedule_refresh=refresh$index; Path=/api/auth; HttpOnly",
            ),
        )

    private val monday = LocalDate(2026, 12, 14)

    @Test
    fun selectedGroupIsPrivateToSession() {
        val api = ScheduleApi(MockEngine { error("Unexpected request") }, store)
        RemoteRepository(api, store).rememberGroup("123-45")
        val restored = RemoteRepository(api, store)
        assertEquals("123-45", restored.selectedGroup())
        restored.clear()
        assertNull(restored.selectedGroup())
    }

    @Test
    fun malformedLoginDoesNotLeaveAnActiveSession() =
        runTest {
            val engine = MockEngine { respond("{}", headers = cookies(1)) }
            val repo = RemoteRepository(ScheduleApi(engine, store), store)

            val failure = assertFailsWith<Problem> { repo.login("student@example.org", "test") }

            assertEquals(502, failure.status)
            assertFalse(repo.signedIn)
            assertNull(store.get("profile"))
        }

    @Test
    fun corruptCachePreservesOriginalNetworkFailure() =
        runTest {
            store.put("profile", Entry("{}", 1))
            val engine = MockEngine { respond("", HttpStatusCode.ServiceUnavailable) }
            val repo = RemoteRepository(ScheduleApi(engine, store), store)

            val failure = assertFailsWith<Problem> { repo.profile() }

            assertEquals(503, failure.status)
        }

    @Test
    fun malformedResponseKeepsLastValidProfile() =
        runTest {
            store.put("profile", Entry(profile, 1))
            val engine = MockEngine { respond("{}") }
            val repo = RemoteRepository(ScheduleApi(engine, store), store)

            val saved = repo.profile()

            assertEquals(502, saved.failure)
            assertEquals("123-45", saved.data.group)
            assertEquals(Entry(profile, 1), store.get("profile"))
        }

    @Test
    fun loginCookieAndUnauthorized() =
        runTest {
            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/api/auth/login" -> {
                            assertEquals(HttpMethod.Post, request.method)
                            respond(
                                profile,
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.SetCookie, "schedule_session=test; Path=/api; HttpOnly"),
                            )
                        }
                        else -> {
                            assertEquals("schedule_session=test", request.headers[HttpHeaders.Cookie])
                            respond("", HttpStatusCode.Unauthorized)
                        }
                    }
                }
            val repo = RemoteRepository(ScheduleApi(engine, store), store)
            repo.login("student@example.org", "test", remember = false)
            assertTrue(repo.signedIn)
            assertEquals(401, assertFailsWith<Problem> { repo.profile() }.status)
            assertFalse(repo.signedIn)
        }

    @Test
    fun rememberedLoginRenewsOnceAfterRestartAndLogoutClearsSecrets() =
        runTest {
            var renewals = 0

            fun repository() =
                mockRepository { request ->
                    val cookie = request.headers[HttpHeaders.Cookie]
                    when (request.url.encodedPath) {
                        "/api/auth/login" -> {
                            assertNull(cookie)
                            val body = json.parseToJsonElement((request.body as TextContent).text).jsonObject
                            assertEquals(JsonPrimitive(true), body["remember_me"])
                            respond(profile, headers = cookies(1))
                        }
                        "/api/auth/refresh" -> {
                            assertEquals(HttpMethod.Post, request.method)
                            assertEquals("schedule_refresh=refresh1", cookie)
                            renewals++
                            respond("", HttpStatusCode.NoContent, cookies(2))
                        }
                        "/api/auth/logout" -> {
                            assertEquals("schedule_session=token2; schedule_refresh=refresh2", cookie)
                            respond("", HttpStatusCode.NoContent)
                        }
                        else ->
                            if (cookie == "schedule_session=token2") {
                                respond("""{"days":[],"freshness":"fresh"}""")
                            } else {
                                assertEquals("schedule_session=token1", cookie)
                                delay(10)
                                respond("", HttpStatusCode.Unauthorized)
                            }
                    }
                }
            repository().login("student@example.org", "test", remember = true)
            val restored = repository()
            val first = async { restored.week(monday, null) }
            val second = async { restored.week(monday.shift(7), null) }
            assertEquals("fresh", first.await().freshness)
            assertEquals("fresh", second.await().freshness)
            assertEquals(1, renewals)
            restored.logout()
            assertNull(store.refreshToken)
            assertFalse(repository().signedIn)
        }

    @Test
    fun offlineLogoutCannotRestoreAccount() =
        runTest {
            store.token = "session"
            store.refreshToken = "saved"
            store.put("profile", Entry("profile", 1))
            val repo = mockRepository { error("Offline") }
            assertFailsWith<Problem> { repo.logout() }
            assertFalse(repo.signedIn)
            assertNull(store.refreshToken)
            assertNull(store.get("profile"))
        }

    @Test
    fun rejectedRefreshDoesNotLoop() =
        runTest {
            store.token = "expired"
            store.refreshToken = "expired-refresh"
            var requests = 0
            val repo =
                mockRepository {
                    requests++
                    respond("", HttpStatusCode.Unauthorized)
                }
            assertEquals(401, assertFailsWith<Problem> { repo.profile() }.status)
            assertEquals(2, requests)
            assertFalse(repo.signedIn)
        }

    @Test
    fun registrationUsesReturnedProfileAndPasswordChangeEndsSession() =
        runTest {
            val repo =
                mockRepository { request ->
                    val body = json.parseToJsonElement((request.body as TextContent).text).jsonObject
                    when (request.url.encodedPath) {
                        "/api/auth/register" -> {
                            assertEquals(JsonPrimitive(true), body["remember_me"])
                            assertEquals(JsonPrimitive("123-45"), body["group_number"])
                            assertEquals(JsonPrimitive("student@example.org"), body["email"])
                            respond(profile, HttpStatusCode.Created, cookies(1))
                        }
                        "/api/profile" -> {
                            assertEquals(HttpMethod.Patch, request.method)
                            respond(profile)
                        }
                        else -> error("Unexpected request")
                    }
                }
            val user = repo.register(Fields(" student@example.org ", group = " 123-45 "), "password1234")
            assertEquals("Иван", user.first)
            assertNotNull(store.get("profile"))
            repo.update(Fields(""), "password1234", "newpassword12")
            assertFalse(repo.signedIn)
            assertNull(store.get("profile"))
        }

    @Test
    fun transientRefreshFailureKeepsSessionAndSavedWeek() =
        runTest {
            store.replace("expired", "valid")
            store.put("week/$monday/", Entry("""{"freshness":"cached","days":[]}""", 1))
            val repo =
                mockRepository {
                    respond(
                        "",
                        if (it.url.encodedPath == "/api/auth/refresh") {
                            HttpStatusCode.ServiceUnavailable
                        } else {
                            HttpStatusCode.Unauthorized
                        },
                    )
                }
            assertEquals(503, repo.week(monday, null).failure)
            assertEquals("valid", store.refreshToken)
        }

    @Test
    fun conditionalNewsSurviveColdStartAndNotModified() =
        runTest {
            var calls = 0
            val repo =
                mockRepository { request ->
                    assertNull(request.headers[HttpHeaders.Cookie])
                    when (++calls) {
                        1 -> respond("", HttpStatusCode.ServiceUnavailable)
                        2 -> respond("""{"items":[]}""", headers = headersOf(HttpHeaders.ETag, "W/\"one\""))
                        else -> {
                            assertEquals("\"one\"", request.headers[HttpHeaders.IfNoneMatch])
                            respond("", HttpStatusCode.NotModified)
                        }
                    }
                }
            assertEquals(repo.news().data, repo.news().data)
            assertEquals(3, calls)
        }

    @Test
    fun missingTimeAndRoomDoNotDiscardTheWeek() =
        runTest {
            val repo =
                mockRepository {
                    assertEquals("123-45", it.url.parameters["group"])
                    respond(
                        """{"days":[{"date":"$monday","lessons":[
                {"date":"$monday","start":null,"end":null,"room":null,"teachers":[],
                "group":"123-45","subject":"Практика","subgroup":null,"source_url":""},
                {"date":"$monday","start":"9:00:00","end":"10:30","room":"1","teachers":[],
                "group":"123-45","subject":"Лекция","subgroup":null,"source_url":""}
            ]}],"freshness":"fresh"}""",
                    )
                }
            val student = Profile("", "", "", "", "123-45", false)
            val result = LoadWeek(repo)(student, monday, null).data
            assertEquals(2, result.size)
            assertEquals("09:00 – 10:30", result.first().timeLabel)
            assertNull(result.last().begins)
            assertEquals("", result.last().room)
            assertEquals(1, DayPlan(result, monday).bells.size)
        }

    @Test
    fun offlineCacheIsScopedToWeekAndGroup() =
        runTest {
            var online = true
            val engine =
                MockEngine { request ->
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

    @Test
    fun distinguishesEmptyDayFromMissingDateEvenInCache() =
        runTest {
            val repo =
                mockRepository {
                    respond("""{"days":[{"date":"2026-12-14","lessons":[]}],"freshness":"fresh"}""")
                }
            val result = repo.week(monday, null)
            assertTrue(result.data.isEmpty())
            assertEquals(setOf(monday), result.coveredDays)
            assertEquals(result.coveredDays, repo.cachedWeek(monday, null)?.coveredDays)
        }

    @Test
    fun backgroundNewsCannotChangeSession() =
        runTest {
            store.token = "private"
            val repo =
                mockRepository { request ->
                    assertNull(request.headers[HttpHeaders.Cookie])
                    respond("", HttpStatusCode.Unauthorized)
                }
            assertEquals(401, assertFailsWith<Problem> { repo.news() }.status)
            assertEquals("private", store.token)
        }

    @Test
    fun publicNewsSurviveLogoutAndOutage() =
        runTest {
            var status = HttpStatusCode.OK
            val repo =
                mockRepository {
                    respond("""{"items":[]}""", status)
                }
            val snapshot = repo.news()
            repo.logout()
            assertEquals(snapshot.copy(freshness = "local"), repo.cachedNews())
            status = HttpStatusCode.ServiceUnavailable
            assertEquals(503, repo.news().failure)
            status = HttpStatusCode.Forbidden
            assertEquals(403, assertFailsWith<Problem> { repo.news() }.status)
        }

    @Test
    fun partialProfileUpdateSendsOnlyProvidedFields() =
        runTest {
            var patchBody: String? = null
            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/api/profile" -> {
                            if (request.method == HttpMethod.Patch) {
                                patchBody = (request.body as TextContent).text
                            }
                            respond(
                                """{
                        "email": "student@example.org",
                        "first_name": "Иван",
                        "last_name": "Иванов",
                        "middle_name": "Сергеевич",
                        "group_number": "123-45",
                        "role": "student"
                    }""",
                                HttpStatusCode.OK,
                            )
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

    @Test
    fun adminRoleCanFilterGroups() {
        val adminProfileJson = """{
            "email": "admin@example.org",
            "first_name": "Админ",
            "last_name": "Админов",
            "middle_name": "",
            "group_number": "123-45",
            "role": "admin"
        }"""
        val profile = json.decodeFromString<ProfileDto>(adminProfileJson).domain()
        assertTrue(profile.admin)
        assertTrue(profile.canFilterGroups)
    }
}
