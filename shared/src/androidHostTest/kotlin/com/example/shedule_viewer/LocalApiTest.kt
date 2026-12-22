package com.example.shedule_viewer

import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Assume.assumeTrue
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Opt in only with the backend's disposable SQLite database and bundled PDF fixtures.
class LocalApiTest {
    @Test
    fun studentLifecycle() {
        assumeTrue(System.getenv("MPU_LOCAL_TEST") == "1")
        val engine =
            OkHttp.create {
                addInterceptor { chain ->
                    val request = chain.request()
                    val local =
                        request.url
                            .newBuilder()
                            .scheme("http")
                            .host("127.0.0.1")
                            .port(18374)
                            .build()
                    chain.proceed(request.newBuilder().url(local).build())
                }
            }
        try {
            runBlocking {
                val store = Memory()
                val repo = RemoteRepository(ScheduleApi(engine, store), store)
                val fields = Fields("test-${UUID.randomUUID()}@example.org", "Иван", "Иванов", "Иванович", "261-12")
                val password = UUID.randomUUID().toString()
                val student = repo.register(fields, password)
                assertEquals(fields.group, student.group)
                assertNotNull(store.refreshToken)
                repo.logout()
                assertFalse(repo.signedIn)
                assertEquals(student, repo.login(fields.email, password))
                val refresh = assertNotNull(store.refreshToken)
                store.token = null
                val profile = async { repo.profile() }
                val week = async { repo.week(LocalDate(2026, 9, 28), null) }
                assertEquals(student, profile.await().data)
                val result = week.await()
                assertNull(result.failure)
                assertEquals(7, result.coveredDays?.size)
                assertTrue(result.data.any { it.subject == "География" && it.room == "214" })
                assertNotEquals(refresh, store.refreshToken)
                assertEquals(fields.group, repo.groups().single().group)
                assertEquals("", repo.update(fields.copy(middle = ""), password, null).middle)
                assertEquals("", repo.profile().data.middle)
                repo.update(fields, password, UUID.randomUUID().toString())
                assertFalse(repo.signedIn)
            }
        } finally {
            engine.close()
        }
    }
}
