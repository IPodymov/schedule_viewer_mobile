package com.example.shedule_viewer

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.*
import kotlin.time.Clock

data class Entry(val payload: String, val saved: Long)
interface Cache {
    fun get(key: String): Entry?
    fun put(key: String, entry: Entry)
    fun clearPrivate()
}

class RemoteRepository(private val api: ScheduleApi, private val cache: Cache) : Repository {
    override val signedIn get() = api.signedIn

    private suspend fun <T> cached(
        key: String, fetch: suspend () -> String, decode: (String, Long) -> Snapshot<T>
    ): Snapshot<T> {
        val raw = try {
            fetch()
        } catch (error: Problem) {
            if (error.status == 401 && key != "news") clear()
            if (error.status in 400..499 && error.status != 408) throw error
            val stored = cache.get(key) ?: throw error
            return decode(stored.payload, stored.saved).copy(freshness = "offline", failure = error.status)
        }
        val stamp = Clock.System.now().toEpochMilliseconds()
        val result = decode(raw, stamp)
        cache.put(key, Entry(raw, stamp))
        return result
    }

    private fun weekKey(date: LocalDate, group: String?) = "week/${date.monday()}/${group.orEmpty()}"

    private fun decodeWeek(raw: String, saved: Long): Snapshot<List<Lesson>> {
        val dto = json.decodeFromString<WeekDto>(raw)
        val dates = dto.days.mapNotNull { it.date?.let { date -> LocalDate.parse(date) } }
        return Snapshot(
            dto.days.flatMap { it.lessons }.map { it.domain() }, saved, dto.freshness,
            coveredDays = dates.toSet().takeIf { dates.size == dto.days.size }
        )
    }

    override fun cachedWeek(date: LocalDate, group: String?): Snapshot<List<Lesson>>? {
        val entry = cache.get(weekKey(date, group)) ?: return null
        return runCatching { decodeWeek(entry.payload, entry.saved).copy(freshness = "cached") }.getOrNull()
    }

    override suspend fun week(date: LocalDate, group: String?) = cached(
        weekKey(date, group),
        { api.request("schedule", date = date.toString(), group = group) },
        ::decodeWeek
    )

    private fun decodeNews(raw: String) = json.decodeFromString<NewsDto>(raw).items.map {
        Article(it.title, it.date, it.image, it.text, it.url)
    }

    override fun cachedNews(): Snapshot<List<Article>>? {
        val entry = cache.get("news") ?: return null
        return runCatching { Snapshot(decodeNews(entry.payload), entry.saved, "local") }.getOrNull()
    }

    override suspend fun news() = cached("news", { api.request("news") }) { raw, saved ->
        Snapshot(decodeNews(raw), saved, "fresh")
    }

    override suspend fun groups() = cached("groups", { api.request("groups") }) { raw, saved ->
        Snapshot(json.decodeFromString<GroupsDto>(raw).groups.map { it.group }, saved, "fresh")
    }.data

    override suspend fun profile() = cached("profile", { api.request("profile") }) { raw, saved ->
        Snapshot(json.decodeFromString<ProfileDto>(raw).domain(), saved, "fresh")
    }

    override suspend fun login(email: String, password: String, remember: Boolean) {
        clear()
        api.request("auth/login", buildJsonObject {
            put("email", email)
            put("password", password)
        })
        if (remember) api.rememberLogin(email, password)
    }

    private fun JsonObjectBuilder.identity(fields: Fields) {
        put("email", fields.email)
        put("first_name", fields.first)
        put("last_name", fields.last)
        put("middle_name", fields.middle)
    }

    override suspend fun register(fields: Fields, password: String, remember: Boolean) {
        clear()
        val raw = api.request("auth/register", buildJsonObject {
            identity(fields)
            put("group_number", fields.group)
            put("password", password)
        })
        if (remember) api.rememberLogin(fields.email, password)
        cache.put("profile", Entry(raw, Clock.System.now().toEpochMilliseconds()))
    }

    override suspend fun update(fields: Fields, password: String, replacement: String?) {
        val raw = api.request("profile", buildJsonObject {
            if (fields.email.isNotBlank()) put("email", fields.email.trim())
            if (fields.first.isNotBlank()) put("first_name", fields.first.trim())
            if (fields.last.isNotBlank()) put("last_name", fields.last.trim())
            if (fields.middle.isNotBlank()) put("middle_name", fields.middle.trim())
            put("current_password", password)
            if (!replacement.isNullOrBlank()) put("new_password", replacement)
        })
        val email = json.decodeFromString<ProfileDto>(raw).email
        api.profileChanged(email, replacement ?: password, replacement != null)
        if (!signedIn) clear()
        else cache.put("profile", Entry(raw, Clock.System.now().toEpochMilliseconds()))
    }

    override suspend fun logout() {
        try { api.request("auth/logout") } finally { clear() }
    }

    override fun clear() {
        api.forget()
        cache.clearPrivate()
    }
}
