package com.example.shedule_viewer.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.shedule_viewer.*
import com.example.shedule_viewer.platform.BellStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.datetime.*
import kotlin.time.Clock

interface Reminders {
    suspend fun enabled(): Boolean
    suspend fun apply(enabled: Boolean, week: List<Lesson>, monday: LocalDate)
}

@kotlinx.serialization.Serializable
enum class Screen {
    LOGIN, REGISTER, SCHEDULE, GROUPS, LESSON, BELLS, NEWS,
    ARTICLE, MESSAGES, PROFILE, EDIT, SETTINGS, ABOUT
}

val Screen.label
    get() = when (this) {
        Screen.LOGIN -> R.string.login
        Screen.REGISTER -> R.string.register
        Screen.SCHEDULE -> R.string.schedule
        Screen.GROUPS -> R.string.groups
        Screen.LESSON -> R.string.lesson
        Screen.BELLS -> R.string.bells
        Screen.NEWS -> R.string.news
        Screen.ARTICLE -> R.string.article
        Screen.MESSAGES -> R.string.messages
        Screen.PROFILE -> R.string.profile
        Screen.EDIT -> R.string.edit
        Screen.SETTINGS -> R.string.settings
        Screen.ABOUT -> R.string.about
    }

data class UiState(
    val user: Profile? = null,
    val restoring: Boolean = true,
    val busy: Boolean = false,
    val error: Int? = null,
    val retrySession: Boolean = false,
    val expired: Boolean = false,
    val clock: LocalDateTime = now(),
    val day: LocalDate = clock.date,
    val filter: String? = null,
    val week: Snapshot<List<Lesson>>? = null,
    val news: Snapshot<List<Article>>? = null,
    val newsLoading: Boolean = false,
    val newsError: Int? = null,
    val groups: List<String>? = null,
    val lesson: Lesson? = null,
    val article: Article? = null,
    val alerts: Boolean = false
) {
    val plan get() = DayPlan(week?.data.orEmpty(), day)
}

class PlannerModel(
    private val repo: Repository,
    private val reminders: Reminders,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val bellStore: BellStore? = null
) : ViewModel() {
    private val bellData = MutableStateFlow(defaultBells)
    internal val bells = bellData.asStateFlow()

    internal suspend fun syncBells() = withContext(io) {
        bellStore?.sync { bellData.value = it }
    }

    private val mutable = MutableStateFlow(UiState())
    val state = mutable.asStateFlow()
    private val current get() = state.value
    private var task: Job? = null
    private var newsTask: Job? = null
    private val load = LoadWeek(repo)

    init {
        viewModelScope.launch {
            while (isActive) {
                mutable.update { it.copy(clock = now()) }
                delay(15000)
            }
        }
        restore()
    }

    private fun runTask(timed: Boolean = false, loadsWeek: Boolean = false, quiet: Boolean = false, work: suspend () -> Unit) {
        val previous = task
        previous?.cancel()
        mutable.update { it.copy(busy = !quiet, error = null, retrySession = false, expired = false) }
        task = viewModelScope.launch(io) {
            try {
                if (timed) {
                    withTimeoutOrNull(10_000) {
                        previous?.join()
                        work()
                    } ?: throw Problem(408)
                } else {
                    previous?.join()
                    work()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val status = (e as? Problem)?.status ?: -1
                val expired = status == 401 && (current.restoring || current.user != null)
                if (status == 401) reset()
                mutable.update {
                    it.copy(
                        error = status, restoring = false, expired = expired,
                        week = if (loadsWeek && status in listOf(400, 403)) null else it.week,
                        retrySession = it.user == null && repo.signedIn
                    )
                }
            } finally {
                if (isActive) mutable.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun reset() {
        repo.clear()
        mutable.value = UiState(restoring = false)
        reminders.apply(false, emptyList(), current.day.monday())
    }

    fun restore() {
        mutable.update { it.copy(restoring = true) }
        runTask(timed = true, loadsWeek = true) {
            if (repo.signedIn) account() else reset()
        }
    }

    private suspend fun account() = coroutineScope {
        val initial = current
        // Both roles request their own schedule without a group on sign-in.
        val week = async {
            try {
                Result.success(load.personal(initial.day))
            } catch (error: Problem) {
                // Invalidate the session immediately, even if the profile is still loading.
                if (error.status == 401) throw error
                Result.failure(error)
            }
        }
        val alerts = async { reminders.enabled() }
        val profile = repo.profile()
        val enabled = alerts.await()
        mutable.update {
            it.copy(
                user = profile.data, restoring = false, alerts = enabled
            )
        }
        if (!week.isCompleted) previewWeek(initial.day, null)
        publishWeek(initial, week.await().getOrThrow())
        viewModelScope.launch { if (current.user != null) loadNews() }
    }

    fun submit(
        page: Screen,
        fields: Fields,
        password: String,
        replacement: String,
        done: () -> Unit
    ) {
        runTask(timed = page != Screen.EDIT, loadsWeek = page != Screen.EDIT) {
            when (page) {
                Screen.REGISTER -> repo.register(fields, password, remember = true)
                Screen.LOGIN -> repo.login(fields.email, password, remember = true)
                Screen.EDIT -> {
                    repo.update(fields, password, replacement.ifEmpty { null })
                    if (!repo.signedIn) {
                        reset()
                        return@runTask
                    }
                    val updatedProfile = try {
                        repo.profile().data
                    } catch (error: Problem) {
                        if (error.status == 401) throw error
                        null
                    }
                    mutable.update { state ->
                        state.copy(
                            user = updatedProfile ?: state.user?.copy(
                                email = fields.email.trim().lowercase()
                                    .ifEmpty { state.user.email },
                                first = fields.first.trim().ifEmpty { state.user.first },
                                last = fields.last.trim().ifEmpty { state.user.last },
                                middle = fields.middle.trim().ifEmpty { state.user.middle }
                            )
                        )
                    }
                    withContext(Dispatchers.Main) { done() }
                    return@runTask
                }

                else -> return@runTask
            }
            account()
        }
    }

    fun logout() = runTask {
        try {
            withTimeoutOrNull(5000) { repo.logout() }
        } catch (_: Problem) {
            // Local revocation must also work without a connection.
        } finally {
            withContext(NonCancellable) { reset() }
        }
    }

    private suspend fun fetchWeek() {
        val initial = current
        val user = initial.user ?: return
        if (initial.week == null) previewWeek(initial.day, initial.filter.takeIf { user.teacher })
        publishWeek(initial, load(user, initial.day, initial.filter))
    }

    private suspend fun previewWeek(day: LocalDate, group: String?) {
        val cached = load.cached(day, group) ?: return
        currentCoroutineContext().ensureActive()
        mutable.update { it.copy(week = cached) }
    }

    private suspend fun publishWeek(initial: UiState, result: Snapshot<List<Lesson>>) {
        currentCoroutineContext().ensureActive()
        mutable.update { it.copy(week = result) }
        if (current.alerts && initial.filter == null) {
            reminders.apply(true, result.data, initial.day.monday())
        }
    }

    fun date(day: LocalDate, group: String? = current.filter) {
        val reload =
            current.day.monday() != day.monday() || group != current.filter || current.week == null
        mutable.update { it.copy(day = day, filter = group, week = if (reload) null else it.week) }
        if (reload) refresh(Screen.SCHEDULE)
    }

    private fun Snapshot<List<Article>>.isRecent() =
        failure == null && Clock.System.now().toEpochMilliseconds() - saved in 0L until 5 * 60_000L

    fun loadNews(force: Boolean = false) {
        if (newsTask?.isActive == true || (!force && current.news?.isRecent() == true)) return
        newsTask = viewModelScope.launch {
            mutable.update { it.copy(newsLoading = true, newsError = null) }
            try {
                if (current.news == null) {
                    val cached = withContext(io) { repo.cachedNews() }
                    if (cached != null) {
                        mutable.update { it.copy(news = cached) }
                        if (!force && cached.isRecent()) return@launch
                    }
                }
                val result = withTimeoutOrNull(10_000) {
                    withContext(io) { repo.news() }
                } ?: throw Problem(0)
                mutable.update { it.copy(news = result) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val status = (e as? Problem)?.status ?: -1
                mutable.update { state ->
                    if (state.news == null) state.copy(newsError = status)
                    else state.copy(news = state.news.copy(freshness = "offline", failure = status))
                }
            } finally {
                mutable.update { it.copy(newsLoading = false) }
            }
        }
    }

    internal fun refreshWeekIfNeeded() {
        val state = current
        if (state.user == null || state.busy || task?.isActive == true || state.error in listOf(400, 403)) return
        val week = state.week
        if (week != null && week.failure == null && state.error == null &&
            Clock.System.now().toEpochMilliseconds() - week.saved in 0L until 5 * 60_000L
        ) return
        runTask(timed = true, loadsWeek = true, quiet = week != null) { fetchWeek() }
    }

    fun refresh(page: Screen) {
        if (page == Screen.NEWS) return loadNews(force = true)
        runTask(timed = true, loadsWeek = page == Screen.SCHEDULE) {
            if (page == Screen.PROFILE) {
                val profile = repo.profile()
                mutable.update { it.copy(user = profile.data) }
            } else if (page == Screen.GROUPS) {
                val result = repo.groups()
                mutable.update { it.copy(groups = result) }
            } else fetchWeek()
        }
    }

    fun toggle(value: Boolean) = runTask {
        val data =
            if (!value) emptyList() else current.week?.data?.takeIf { current.filter == null }
                ?: load(current.user ?: return@runTask, current.day, null).data
        reminders.apply(value, data, current.day.monday())
        mutable.update { it.copy(alerts = value) }
    }

    fun select(item: Lesson) = mutable.update { it.copy(lesson = item) }
    fun select(item: Article) = mutable.update { it.copy(article = item) }
    fun leaveTab() {
        task?.cancel()
        mutable.update { it.copy(busy = false, error = null) }
    }

    fun dismiss() = mutable.update { it.copy(error = null, retrySession = false, expired = false) }
}
