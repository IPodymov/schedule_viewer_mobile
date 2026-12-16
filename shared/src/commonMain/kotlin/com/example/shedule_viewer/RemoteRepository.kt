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
        key: String, fetch: suspend () -> String, decode: (String) -> Pair<T, String>
    ): Snapshot<T> {
        val raw = try {
            fetch()
        } catch (error: Problem) {
            if (error.status == 401 && key != "news") clear()
            if (error.status in 400..499) throw error
            val stored = cache.get(key) ?: throw error
            return Snapshot(decode(stored.payload).first, stored.saved, "offline", error.status)
        }
        val (value, freshness) = decode(raw)
        val stamp = Clock.System.now().toEpochMilliseconds()
        cache.put(key, Entry(raw, stamp))
        return Snapshot(value, stamp, freshness)
    }

    private fun weekKey(date: LocalDate, group: String?) = "week/${date.monday()}/${group.orEmpty()}"

    private fun decodeWeek(raw: String): Pair<List<Lesson>, String> {
        val dto = json.decodeFromString<WeekDto>(raw)
        return dto.days.flatMap { it.lessons }.map { it.domain() } to dto.freshness
    }

    override fun cachedWeek(date: LocalDate, group: String?): Snapshot<List<Lesson>>? {
        val entry = cache.get(weekKey(date, group)) ?: return null
        return runCatching { Snapshot(decodeWeek(entry.payload).first, entry.saved, "cached") }.getOrNull()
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

    override suspend fun news() = cached("news", { api.request("news") }) {
        decodeNews(it) to "fresh"
    }

    override suspend fun groups() = cached("groups", { api.request("groups") }) { raw ->
        json.decodeFromString<GroupsDto>(raw).groups.map { it.group } to "fresh"
    }.data

    override suspend fun profile() = cached("profile", { api.request("profile") }) {
        json.decodeFromString<ProfileDto>(it).domain() to "fresh"
    }

    override suspend fun login(email: String, password: String) {
        cache.clearPrivate()
        api.request("auth/login", buildJsonObject {
            put("email", email)
            put("password", password)
        })
    }

    private fun JsonObjectBuilder.identity(fields: Fields) {
        put("email", fields.email)
        put("first_name", fields.first)
        put("last_name", fields.last)
        put("middle_name", fields.middle)
    }

    override suspend fun register(fields: Fields, password: String) {
        cache.clearPrivate()
        val raw = api.request("auth/register", buildJsonObject {
            identity(fields)
            put("group_number", fields.group)
            put("password", password)
        })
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
        if (replacement != null || !signedIn) clear()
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
