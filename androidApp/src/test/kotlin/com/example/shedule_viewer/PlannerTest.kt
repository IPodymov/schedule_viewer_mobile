package com.example.shedule_viewer

import androidx.lifecycle.viewModelScope
import com.example.shedule_viewer.presentation.PlannerModel
import com.example.shedule_viewer.presentation.Reminders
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
    override suspend fun enabled() = false
    override suspend fun apply(enabled: Boolean, week: List<Lesson>, monday: LocalDate) {}
    override suspend fun login(email: String, password: String) {}
    override suspend fun register(fields: Fields, password: String) {}
    override suspend fun update(fields: Fields, password: String, replacement: String?) {}
    override suspend fun logout() = clear()
    override fun clear() { signedIn = false }
    override suspend fun profile() = Snapshot(Profile("", "", "", "", "", teacher), 1, "fresh")
    override suspend fun groups() = emptyList<String>()
    override suspend fun news() = Snapshot(emptyList<Article>(), 1, "fresh")
    override suspend fun week(date: LocalDate, group: String?): Snapshot<List<Lesson>> {
        calls++
        if (denied) throw Problem(401)
        requested = group
        val lesson = Lesson(date, LocalTime(12, 0), LocalTime(13, 30), "", listOf(), "", "", null, "")
        return Snapshot(listOf(lesson, lesson.copy(start = LocalTime(8, 30))), 1, "cached")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlannerTest {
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
