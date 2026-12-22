package com.example.shedule_viewer

import com.example.shedule_viewer.presentation.defaultBells
import com.example.shedule_viewer.presentation.parseBells
import com.example.shedule_viewer.presentation.defaultBellText
import kotlin.test.assertFailsWith
import kotlinx.datetime.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BellScheduleTest {
    @Test fun acceptsChangedTimesAndRejectsBrokenCopies() {
        val updated = parseBells(defaultBellText.replace("20:20", "20:25"))
        assertTrue(updated.wednesday.last().times.endsWith("20:25"))
        assertFailsWith<IllegalArgumentException> { parseBells(defaultBellText.substringBefore("Среда")) }
        assertFailsWith<IllegalArgumentException> { parseBells(defaultBellText.replace("20:20", "18:00")) }
        assertFailsWith<IllegalArgumentException> { parseBells(defaultBellText.replace("1,3", "2,4")) }
    }

    @Test fun sixPairsOnEachCollegeDay() {
        for (day in DayOfWeek.entries) {
            val rows = defaultBells.forDay(day)
            if (day == DayOfWeek.SUNDAY) {
                assertTrue(rows.isEmpty())
                continue
            }
            assertEquals((1..6).toList(), rows.mapNotNull { it.number })
            assertTrue(rows.filter { it.number != null }.all { it.times.lines().size == 2 })
            val end = if (day == DayOfWeek.WEDNESDAY) "20:20" else "19:40"
            assertTrue(rows.last().times.endsWith(end))
        }
    }

    @Test fun wednesdayLunchAndClassHourAlternateByCourse() {
        val breaks = defaultBells.forDay(DayOfWeek.WEDNESDAY).filter { it.number == null }
        assertEquals("12:10 – 12:40 · 1 и 3 курсы\n12:40 – 13:10 · 2 и 4 курсы", breaks.first().times)
        assertEquals("12:10 – 12:40 · 2 и 4 курсы\n12:40 – 13:10 · 1 и 3 курсы", breaks.single { it.title == "Обед" }.times)
    }
}
