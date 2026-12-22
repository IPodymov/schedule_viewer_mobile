package com.example.shedule_viewer

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DomainTest {
    private val date = LocalDate(2026, 12, 31)
    private val lesson =
        Lesson(
            date,
            LocalTime(9, 15),
            LocalTime(10, 45),
            "Практика",
            emptyList(),
            "",
            "",
            null,
            "",
        )

    @Test
    fun weeksCrossYear() {
        assertEquals(LocalDate(2026, 12, 28), date.monday())
        assertEquals(LocalDate(2027, 1, 4), date.shift(7).monday())
        assertEquals(date, date.shift(7).shift(-7))
    }

    @Test
    fun currentLessonIsHalfOpen() {
        assertTrue(lesson.current(LocalDateTime(date, lesson.start!!)))
        assertFalse(lesson.current(LocalDateTime(date, lesson.end!!)))
        assertFalse(lesson.current(LocalDateTime(date.shift(1), lesson.start)))
    }

    @Test
    fun bellsForDayUseRealTimes() {
        val plan = DayPlan(listOf(lesson, lesson, lesson.copy(date = date.shift(1))), date)
        assertEquals(2, plan.classes.size)
        assertEquals(listOf(lesson.start to lesson.end), plan.bells)
        assertTrue(DayPlan(listOf(lesson), date.shift(-1)).classes.isEmpty())
    }

    @Test
    fun parsesServerShape() {
        val raw = """{"freshness":"partial","days":[{"date":"2026-12-31","lessons":[{
            "date":"2026-12-31","start":"9:15","end":"10:45","subject":"Практика",
            "teachers":[],"room":"","group":"","subgroup":null,"source_url":"","source_page":1
        }]}]}"""
        assertEquals(
            lesson,
            json
                .decodeFromString<WeekDto>(raw)
                .days
                .single()
                .lessons
                .single()
                .domain(),
        )
    }
}
