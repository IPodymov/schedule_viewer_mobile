package com.example.shedule_viewer

import kotlinx.datetime.*
import kotlin.time.Clock

val campusZone = TimeZone.of("Europe/Moscow")
fun now() = Clock.System.now().toLocalDateTime(campusZone)
fun LocalDate.monday() = minus(dayOfWeek.ordinal, DateTimeUnit.DAY)
fun LocalDate.shift(days: Int) = plus(days, DateTimeUnit.DAY)

data class Profile(
    val email: String, val first: String, val last: String, val middle: String,
    val group: String, val teacher: Boolean
)
data class Fields(
    val email: String, val first: String = "", val last: String = "",
    val middle: String = "", val group: String = ""
)
data class Lesson(
    val date: LocalDate, val start: LocalTime, val end: LocalTime,
    val subject: String, val teachers: List<String>, val room: String,
    val group: String, val subgroup: Int?, val source: String
) {
    fun current(at: LocalDateTime) = date == at.date && at.time >= start && at.time < end
    val begins get() = LocalDateTime(date, start).toInstant(campusZone).toEpochMilliseconds()
}
data class Article(val title: String, val date: String, val image: String?, val text: String, val url: String)
data class Snapshot<T>(val data: T, val saved: Long, val freshness: String, val failure: Int? = null,
    val coveredDays: Set<LocalDate>? = null
)
class Problem(val status: Int) : Exception()

interface Repository {
    val signedIn: Boolean
    suspend fun login(email: String, password: String, remember: Boolean = false)
    suspend fun register(fields: Fields, password: String, remember: Boolean = false)
    suspend fun profile(): Snapshot<Profile>
    suspend fun update(fields: Fields, password: String, replacement: String?)
    suspend fun logout()
    fun clear()
    suspend fun groups(): List<String>
    fun cachedWeek(date: LocalDate, group: String?): Snapshot<List<Lesson>>? = null
    suspend fun week(date: LocalDate, group: String?): Snapshot<List<Lesson>>
    fun cachedNews(): Snapshot<List<Article>>? = null
    suspend fun news(): Snapshot<List<Article>>
}

class LoadWeek(private val repository: Repository) {
    private fun Snapshot<List<Lesson>>.sorted() =
        copy(data = data.sortedWith(compareBy(Lesson::date, Lesson::start, Lesson::end)))

    fun cached(day: LocalDate, group: String?) = repository.cachedWeek(day, group)?.sorted()

    suspend fun personal(day: LocalDate) = repository.week(day, null).sorted()

    suspend operator fun invoke(user: Profile, day: LocalDate, filter: String?) =
        repository.week(day, filter.takeIf { user.teacher }).sorted()
}

class DayPlan(lessons: List<Lesson>, date: LocalDate) {
    val classes = lessons.filter { it.date == date }
    val bells = classes.map { it.start to it.end }.distinct()
}
