package com.example.shedule_viewer

import androidx.lifecycle.viewModelScope
import com.example.shedule_viewer.presentation.PlannerModel
import com.example.shedule_viewer.presentation.Reminders
import com.example.shedule_viewer.presentation.Screen
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.datetime.*
import kotlin.test.*

private class Fake : Repository, Reminders {
    override var signedIn = true
    var teacher = false
    var calls = 0
    var requested: String? = null
    var denied = false
    var loginDelay = 0L
    var profileDelay = 0L
    var weekDelay = 0L
    var savedWeek: Snapshot<List<Lesson>>? = null
    override fun cachedWeek(date: LocalDate, group: String?) = savedWeek
    override suspend fun enabled() = false
    override suspend fun apply(enabled: Boolean, week: List<Lesson>, monday: LocalDate) {}
    override suspend fun login(email: String, password: String) {
        delay(loginDelay)
        signedIn = true
    }
    override suspend fun register(fields: Fields, password: String) {}
    override suspend fun update(fields: Fields, password: String, replacement: String?) {}
    override suspend fun logout() = clear()
    override fun clear() { signedIn = false }
    override suspend fun profile(): Snapshot<Profile> {
        delay(profileDelay)
        return Snapshot(Profile("", "", "", "", "", teacher), 1, "fresh")
    }
    override suspend fun groups() = emptyList<String>()
    override suspend fun news() = Snapshot(emptyList<Article>(), 1, "fresh")
    override suspend fun week(date: LocalDate, group: String?): Snapshot<List<Lesson>> {
        calls++
        delay(weekDelay)
        if (denied) throw Problem(401)
        requested = group
        val lesson = Lesson(date, LocalTime(12, 0), LocalTime(13, 30), "", listOf(), "", "", null, "")
        return Snapshot(listOf(lesson, lesson.copy(start = LocalTime(8, 30))), 1, "cached")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlannerTest {
    private suspend fun TestScope.withPlanner(fake: Fake, check: suspend (PlannerModel) -> Unit) {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val model = PlannerModel(fake, fake, dispatcher)
            try {
                runCurrent()
                check(model)
            } finally {
                model.viewModelScope.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun loginLoadsProfileAndWeekInParallel() = runTest {
        val fake = Fake().apply {
            signedIn = false
            loginDelay = 3_000
            profileDelay = 6_000
            weekDelay = 6_000
        }
        withPlanner(fake) { model ->
            model.submit(Screen.LOGIN, Fields("test@example.org"), "test", "") {}
            advanceTimeBy(9_000)
            runCurrent()
            assertNotNull(model.state.value.user)
            assertNotNull(model.state.value.week)
            assertFalse(model.state.value.busy)
            assertEquals(1, fake.calls)
        }
    }

    @Test fun loginAndWeekShareOneDeadline() = runTest {
        val fake = Fake().apply {
            signedIn = false
            loginDelay = 6_000
            weekDelay = 8_000
        }
        withPlanner(fake) { model ->
            model.submit(Screen.LOGIN, Fields("test@example.org"), "test", "") {}
            advanceTimeBy(10_000)
            assertTrue(model.state.value.busy)
            runCurrent()
            assertFalse(model.state.value.busy)
            assertNotNull(model.state.value.user)
            assertEquals(0, model.state.value.error)
            advanceTimeBy(5_000)
            assertNull(model.state.value.week)
        }
    }

    @Test fun unauthorizedWeekCancelsSlowProfile() = runTest {
        val fake = Fake().apply {
            denied = true
            profileDelay = 20_000
        }
        withPlanner(fake) { model ->
            assertFalse(fake.signedIn)
            assertFalse(model.state.value.busy)
            assertNull(model.state.value.user)
            assertEquals(401, model.state.value.error)
        }
    }

    @Test fun showsSavedWeekDuringRefresh() = runTest {
        val fake = Fake().apply {
            savedWeek = Snapshot(emptyList(), 42, "cached")
            weekDelay = 2_000
        }
        withPlanner(fake) { model ->
            assertEquals(fake.savedWeek, model.state.value.week)
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(2, model.state.value.week?.data?.size)
        }
    }

    @Test fun filtersAndSorts() = runTest {
        val fake = Fake()
        val load = LoadWeek(fake)
        val day = now().date
        val data = load(fake.profile().data, day, "A")
        assertNull(fake.requested)
        assertEquals(LocalTime(8, 30), data.data.first().start)
        fake.teacher = true
        load(fake.profile().data, day, "A")
        assertEquals("A", fake.requested)
    }

    @Test fun restoresAndReusesWeekUntilUnauthorized() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val fake = Fake()
            val model = PlannerModel(fake, fake, dispatcher)
            runCurrent()
            assertNotNull(model.state.value.user)
            val monday = model.state.value.day.monday()
            model.date(monday.shift(2))
            runCurrent()
            assertEquals(1, fake.calls)
            fake.denied = true
            model.date(monday.shift(7))
            runCurrent()
            assertNull(model.state.value.user)
            assertFalse(fake.signedIn)
            assertEquals(401, model.state.value.error)
            model.viewModelScope.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
