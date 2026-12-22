@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.example.shedule_viewer

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

val campusZone = TimeZone.of("Europe/Moscow")

fun now() = Clock.System.now().toLocalDateTime(campusZone)

fun LocalDate.monday() = minus(dayOfWeek.ordinal, DateTimeUnit.DAY)

fun LocalDate.shift(days: Int) = plus(days, DateTimeUnit.DAY)

data class Profile(
    val email: String,
    val first: String,
    val last: String,
    val middle: String,
    val group: String,
    val teacher: Boolean,
    val admin: Boolean = false,
) {
    val canFilterGroups get() = teacher || admin
}

data class GroupOption(
    val group: String,
    val suggestedDate: LocalDate,
)

data class Fields(
    val email: String,
    val first: String = "",
    val last: String = "",
    val middle: String = "",
    val group: String = "",
)

data class Lesson(
    val date: LocalDate,
    val start: LocalTime?,
    val end: LocalTime?,
    val subject: String,
    val teachers: List<String>,
    val room: String,
    val group: String,
    val subgroup: Int?,
    val source: String,
) {
    val timeLabel
        get() =
            when {
                start == null && end == null -> "Время не указано"
                start == null -> "До $end"
                end == null -> "С $start"
                else -> "$start – $end"
            }

    fun current(at: LocalDateTime) =
        date == at.date && start != null && end != null &&
            at.time >= start && at.time < end

    fun finished(time: LocalTime) = end != null && end <= time

    val begins
        get() =
            start?.let {
                LocalDateTime(date, it).toInstant(campusZone).toEpochMilliseconds()
            }
}

data class Article(
    val title: String,
    val date: String,
    val image: String?,
    val text: String,
    val url: String,
)

data class Snapshot<T>(
    val data: T,
    val saved: Long,
    val freshness: String,
    val failure: Int? = null,
    val coveredDays: Set<LocalDate>? = null,
)

class Problem(
    val status: Int,
) : Exception()

interface Repository {
    val signedIn: Boolean

    suspend fun login(
        email: String,
        password: String,
        remember: Boolean = true,
    ): Profile

    suspend fun register(
        fields: Fields,
        password: String,
        remember: Boolean = true,
    ): Profile

    suspend fun profile(): Snapshot<Profile>

    suspend fun update(
        fields: Fields,
        password: String,
        replacement: String?,
    ): Profile

    suspend fun logout()

    fun clear()

    suspend fun groups(): List<GroupOption>

    fun selectedGroup(): String? = null

    fun rememberGroup(group: String) {}

    fun cachedWeek(
        date: LocalDate,
        group: String?,
    ): Snapshot<List<Lesson>>? = null

    suspend fun week(
        date: LocalDate,
        group: String?,
    ): Snapshot<List<Lesson>>

    fun cachedNews(): Snapshot<List<Article>>? = null

    suspend fun news(): Snapshot<List<Article>>
}

class LoadWeek(
    private val repository: Repository,
) {
    private val lessonOrder =
        compareBy<Lesson>(
            Lesson::date,
            { it.start == null },
            Lesson::start,
            Lesson::end,
        )

    private fun Snapshot<List<Lesson>>.sorted() = copy(data = data.sortedWith(lessonOrder))

    fun cached(
        day: LocalDate,
        group: String,
    ) = repository.cachedWeek(day, group)?.sorted()

    suspend fun initialGroup(user: Profile): String? {
        val own = user.group.takeIf { it.isNotBlank() }
        if (!user.canFilterGroups) return own
        return repository.selectedGroup()?.takeIf { it.isNotBlank() }
            ?: own
            ?: repository.groups().firstOrNull { it.group.isNotBlank() }?.group
    }

    suspend operator fun invoke(
        user: Profile,
        day: LocalDate,
        filter: String?,
    ): Snapshot<List<Lesson>> {
        val group =
            filter?.takeIf { user.canFilterGroups && it.isNotBlank() }
                ?: user.group.takeIf { it.isNotBlank() }
                ?: throw Problem(403)
        return repository.week(day, group).sorted()
    }
}

class DayPlan(
    lessons: List<Lesson>,
    date: LocalDate,
) {
    val classes = lessons.filter { it.date == date }
    val bells =
        classes.filter { it.start != null && it.end != null }.map { it.start to it.end }.distinct()
}
