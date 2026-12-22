package com.example.shedule_viewer

import androidx.lifecycle.viewModelScope
import com.example.shedule_viewer.presentation.PlannerModel
import com.example.shedule_viewer.presentation.Reminders
import com.example.shedule_viewer.presentation.Screen
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.datetime.*
import kotlin.test.*
import kotlin.time.Clock

private class Fake : Repository, Reminders {
    override var signedIn = true
    var teacher = false
    var ownGroup = "123-45"
    var selection: String? = null
    override fun selectedGroup() = selection
    override fun rememberGroup(group: String) { selection = group }
    private val user get() = Profile("", "", "", "", ownGroup, teacher)
    var calls = 0
    var requested: String? = null
    var denied = false
    var remembered = false
    var loginDelay = 0L
    var profileDelay = 0L
    var weekSaved = 1L
    var weekDelay = 0L
    var savedWeek: Snapshot<List<Lesson>>? = null
    var previewGroup: String? = null
    override fun cachedWeek(date: LocalDate, group: String?): Snapshot<List<Lesson>>? {
        previewGroup = group
        return savedWeek
    }
    override suspend fun enabled() = false
    override suspend fun apply(enabled: Boolean, week: List<Lesson>, monday: LocalDate) {}
    override suspend fun login(email: String, password: String, remember: Boolean): Profile {
        remembered = remember
        delay(loginDelay)
        signedIn = true
        return user
    }
    override suspend fun register(fields: Fields, password: String, remember: Boolean): Profile =
        login(fields.email, password, remember)
    override suspend fun update(fields: Fields, password: String, replacement: String?) = user
    override suspend fun logout() = clear()
    override fun clear() { signedIn = false }
    override suspend fun profile(): Snapshot<Profile> {
        delay(profileDelay)
        return Snapshot(user, 1, "fresh")
    }
    var options = listOf(GroupOption("A", now().date))
    var groupError: Int? = null
    override suspend fun groups(): List<GroupOption> {
        groupError?.let { throw Problem(it) }
        return options
    }
    var newsCalls = 0
    var newsDelay = 0L
    var savedNews: Snapshot<List<Article>>? = null
    override fun cachedNews() = savedNews
    override suspend fun news(): Snapshot<List<Article>> {
        newsCalls++
        delay(newsDelay)
        return Snapshot(emptyList(), Clock.System.now().toEpochMilliseconds(), "fresh")
    }
    override suspend fun week(date: LocalDate, group: String?): Snapshot<List<Lesson>> {
        calls++
        delay(weekDelay)
        if (denied) throw Problem(401)
        requested = group
        val lesson = Lesson(date, LocalTime(12, 0), LocalTime(13, 30), "", listOf(), "", "", null, "")
        return Snapshot(listOf(lesson, lesson.copy(start = LocalTime(8, 30))), weekSaved, "cached")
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

    @Test fun loginAndRegistrationRememberByDefault() = runTest {
        for (page in listOf(Screen.LOGIN, Screen.REGISTER)) {
            val fake = Fake().apply { signedIn = false }
            withPlanner(fake) { model ->
                model.submit(page, Fields("test@example.org"), "test", "") {}
                runCurrent()
                assertTrue(fake.remembered)
                assertEquals(1, fake.calls)
                assertEquals(fake.ownGroup, fake.requested)
            }
        }
    }

    @Test fun recentWeekIsNotRequestedAgainOnResume() = runTest {
        val fake = Fake().apply { weekSaved = Clock.System.now().toEpochMilliseconds() }
        withPlanner(fake) { model ->
            model.refreshWeekIfNeeded()
            runCurrent()
            assertEquals(1, fake.calls)
        }
    }

    @Test fun cachedWeekRefreshIsSilentAndDoesNotOverlap() = runTest {
        val fake = Fake()
        withPlanner(fake) { model ->
            fake.weekDelay = 1000
            model.refreshWeekIfNeeded()
            model.refreshWeekIfNeeded()
            runCurrent()
            assertEquals(2, fake.calls)
            assertFalse(model.state.value.busy)
            assertNotNull(model.state.value.week)
        }
    }

    @Test fun showsCachedNewsWhileOneBackgroundRequestRuns() = runTest {
        val fake = Fake().apply {
            savedNews = Snapshot(listOf(Article("Вчера", "", null, "", "")), 1, "cached")
            newsDelay = 3_000
        }
        withPlanner(fake) { model ->
            assertFalse(model.state.value.busy)
            assertTrue(model.state.value.newsLoading)
            assertEquals(fake.savedNews, model.state.value.news)
            model.loadNews()
            model.refresh(Screen.NEWS)
            model.leaveTab()
            advanceTimeBy(3_000)
            runCurrent()
            assertEquals(1, fake.newsCalls)
            assertFalse(model.state.value.newsLoading)
            assertEquals("fresh", model.state.value.news?.freshness)
            assertTrue(model.state.value.news!!.data.isEmpty())
        }
    }

    @Test fun recentNewsSkipNetworkUnlessManuallyRefreshed() = runTest {
        val fake = Fake().apply {
            savedNews = Snapshot(emptyList(), Clock.System.now().toEpochMilliseconds(), "cached")
        }
        withPlanner(fake) { model ->
            model.loadNews()
            runCurrent()
            assertEquals(0, fake.newsCalls)
            model.refresh(Screen.NEWS)
            runCurrent()
            assertEquals(1, fake.newsCalls)
        }
    }

    @Test fun newsTimeoutDoesNotInterruptScheduleAndCanBeRetried() = runTest {
        val fake = Fake().apply { newsDelay = 40_000 }
        withPlanner(fake) { model ->
            advanceTimeBy(35_000)
            runCurrent()
            assertFalse(model.state.value.newsLoading)
            assertEquals(408, model.state.value.newsError)
            assertNull(model.state.value.error)
            assertNotNull(model.state.value.week)
            fake.newsDelay = 0
            model.refresh(Screen.NEWS)
            runCurrent()
            assertNull(model.state.value.newsError)
            assertNotNull(model.state.value.news)
        }
    }

    @Test fun profileTimeoutRetriesExistingSession() = runTest {
        val fake = Fake().apply { profileDelay = 40_000 }
        withPlanner(fake) { model ->
            advanceTimeBy(35_001)
            assertTrue(model.state.value.retrySession)
            assertNull(model.state.value.user)
            fake.profileDelay = 0
            model.restore()
            runCurrent()
            assertFalse(model.state.value.retrySession)
            assertNull(model.state.value.error)
            assertNotNull(model.state.value.user)
        }
    }

    @Test fun failedLoginDoesNotOfferSessionRestore() = runTest {
        val fake = Fake().apply {
            signedIn = false
            loginDelay = 40_000
        }
        withPlanner(fake) { model ->
            model.submit(Screen.LOGIN, Fields("test@example.org"), "test", "") {}
            advanceTimeBy(35_001)
            assertEquals(408, model.state.value.error)
            assertFalse(model.state.value.retrySession)
        }
    }

    @Test fun loginUsesReturnedProfileWithoutExtraRequest() = runTest {
        val fake = Fake().apply {
            signedIn = false
            loginDelay = 3_000
            profileDelay = 40_000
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
            weekDelay = 32_000
        }
        withPlanner(fake) { model ->
            model.submit(Screen.LOGIN, Fields("test@example.org"), "test", "") {}
            advanceTimeBy(35_000)
            assertTrue(model.state.value.busy)
            runCurrent()
            assertFalse(model.state.value.busy)
            assertNotNull(model.state.value.user)
            assertEquals(408, model.state.value.error)
            advanceTimeBy(5_000)
            assertNull(model.state.value.week)
        }
    }

    @Test fun unauthorizedWeekClearsSessionAfterProfile() = runTest {
        val fake = Fake().apply {
            denied = true
            profileDelay = 20_000
        }
        withPlanner(fake) { model ->
            assertEquals(0, fake.calls)
            advanceTimeBy(20_000)
            runCurrent()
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

    @Test fun unavailableGroupsNeverRequestAllLessonsAndCanBeRetried() = runTest {
        val fake = Fake().apply {
            teacher = true
            ownGroup = ""
            groupError = 503
        }
        withPlanner(fake) { model ->
            assertNotNull(model.state.value.user)
            assertEquals(503, model.state.value.error)
            assertEquals(0, fake.calls)
            fake.groupError = null
            fake.options = emptyList()
            model.refresh(Screen.SCHEDULE)
            runCurrent()
            assertNull(model.state.value.error)
            assertNull(fake.previewGroup)
            assertEquals(0, fake.calls)
            fake.options = listOf(GroupOption("B", now().date))
            model.refresh(Screen.SCHEDULE)
            runCurrent()
            assertEquals("B", fake.previewGroup)
            assertEquals("B", fake.requested)
            assertEquals(1, fake.calls)
        }
    }

    @Test fun restoresSelectedGroupOnFirstRequest() = runTest {
        val fake = Fake().apply {
            teacher = true
            ownGroup = ""
        }
        withPlanner(fake) { model ->
            assertEquals("A", fake.requested)
            model.date(model.state.value.day, "B")
            runCurrent()
            assertEquals("B", fake.requested)
        }
        fake.calls = 0
        fake.requested = null
        fake.previewGroup = null
        withPlanner(fake) { model ->
            assertEquals("B", model.state.value.filter)
            assertEquals("B", fake.previewGroup)
            assertEquals("B", fake.requested)
            assertEquals(1, fake.calls)
        }
    }

    @Test fun filtersAndSorts() = runTest {
        val fake = Fake()
        val load = LoadWeek(fake)
        val day = now().date
        val data = load(fake.profile().data, day, "A")
        assertEquals(fake.ownGroup, fake.requested)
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
