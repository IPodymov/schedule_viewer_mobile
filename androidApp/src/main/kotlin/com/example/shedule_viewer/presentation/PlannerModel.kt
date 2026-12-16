package com.example.shedule_viewer.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.shedule_viewer.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.datetime.*

interface Reminders {
    suspend fun enabled(): Boolean
    suspend fun apply(enabled: Boolean, week: List<Lesson>, monday: LocalDate)
}

@kotlinx.serialization.Serializable
enum class Screen {
    LOGIN, REGISTER, SCHEDULE, GROUPS, LESSON, BELLS, NEWS,
    ARTICLE, MESSAGES, PROFILE, EDIT, SETTINGS, ABOUT
}

val Screen.label get() = when (this) {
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
    val clock: LocalDateTime = now(),
    val day: LocalDate = clock.date,
    val filter: String? = null,
    val week: Snapshot<List<Lesson>>? = null,
    val news: Snapshot<List<Article>>? = null,
    val groups: List<String>? = null,
    val lesson: Lesson? = null,
    val article: Article? = null,
    val profileOffline: Boolean = false,
    val alerts: Boolean = false
) {
    val plan get() = DayPlan(week?.data.orEmpty(), day)
}

class PlannerModel(
    private val repo: Repository,
    private val reminders: Reminders,
    private val io: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {
    private val mutable = MutableStateFlow(UiState())
    val state = mutable.asStateFlow()
    private val current get() = state.value
    private var task: Job? = null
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

    private fun runTask(work: suspend () -> Unit) {
        val previous = task
        previous?.cancel()
        mutable.update { it.copy(busy = true, error = null) }
        task = viewModelScope.launch(io) {
            previous?.join()
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val status = (e as? Problem)?.status ?: -1
                if (status == 401) reset()
                mutable.update { it.copy(error = status, restoring = false) }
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

    fun restore() = runTask {
        if (repo.signedIn) account() else reset()
    }

    private suspend fun account() {
        val profile = repo.profile()
        val alerts = reminders.enabled()
        mutable.update {
            it.copy(user = profile.data, restoring = false, alerts = alerts,
                profileOffline = profile.failure != null)
        }
        fetchWeek()
    }

    fun submit(
        page: Screen,
        fields: Fields,
        password: String,
        replacement: String,
        done: () -> Unit
    ) {
        runTask {
            when (page) {
                Screen.REGISTER -> repo.register(fields, password)
                Screen.LOGIN -> repo.login(fields.email, password)
                Screen.EDIT -> {
                    repo.update(fields, password, replacement.ifEmpty { null })
                    if (!repo.signedIn) {
                        reset()
                        return@runTask
                    }
                    val updatedProfile = runCatching { repo.profile().data }.getOrNull()
                    mutable.update { state ->
                        state.copy(
                            user = updatedProfile ?: state.user?.copy(
                                email = fields.email.trim().lowercase().ifEmpty { state.user.email },
                                first = fields.first.trim().ifEmpty { state.user.first },
                                last = fields.last.trim().ifEmpty { state.user.last },
                                middle = fields.middle.trim().ifEmpty { state.user.middle }
                            ),
                            profileOffline = false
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
        val result = load(initial.user ?: return, initial.day, initial.filter)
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

    fun refresh(page: Screen) = runTask {
        when (page) {
            Screen.NEWS -> {
                val result = repo.news()
                mutable.update { it.copy(news = result) }
            }

            Screen.GROUPS -> {
                val result = repo.groups()
                mutable.update { it.copy(groups = result) }
            }

            else -> fetchWeek()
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

    fun dismiss() = mutable.update { it.copy(error = null) }
}
