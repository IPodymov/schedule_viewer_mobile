package com.example.shedule_viewer

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class ProfileDto(
    val email: String,
    @SerialName("first_name") val first: String,
    @SerialName("last_name") val last: String,
    @SerialName("middle_name") val middle: String,
    @SerialName("group_number") val group: String,
    val role: String,
) {
    fun domain() =
        Profile(
            email,
            first,
            last,
            middle,
            group,
            teacher = role.equals("teacher", ignoreCase = true),
            admin = role.equals("admin", ignoreCase = true) || role.equals("administrator", ignoreCase = true),
        )
}

@Serializable
internal data class GroupsDto(
    val groups: List<GroupDto>,
)

@Serializable
internal data class GroupDto(
    val group: String,
    @SerialName("suggested_date") val suggestedDate: String,
)

@Serializable
internal data class WeekDto(
    val freshness: String,
    val days: List<DayDto>,
)

@Serializable
internal data class DayDto(
    val lessons: List<LessonDto>,
    val date: String? = null,
)

@Serializable
internal data class LessonDto(
    val date: String,
    val start: String?,
    val end: String?,
    val subject: String,
    val teachers: List<String>,
    val room: String?,
    val group: String,
    val subgroup: Int?,
    @SerialName("source_url") val source: String,
) {
    fun domain() =
        Lesson(
            LocalDate.parse(date),
            time(start),
            time(end),
            subject,
            teachers,
            room.orEmpty(),
            group,
            subgroup,
            source,
        )

    private fun time(value: String?) =
        value?.trim()?.let {
            val normalized = if (it.indexOf(':') == 1) "0$it" else it
            runCatching { LocalTime.parse(normalized) }.getOrNull()
        }
}

@Serializable
internal data class NewsDto(
    val items: List<ArticleDto>,
)

@Serializable
internal data class ArticleDto(
    val title: String,
    @SerialName("published_on") val date: String,
    @SerialName("image_url") val image: String?,
    val text: String,
    val url: String,
)
