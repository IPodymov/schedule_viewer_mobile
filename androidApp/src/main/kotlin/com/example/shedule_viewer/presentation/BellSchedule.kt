package com.example.shedule_viewer.presentation

import kotlinx.datetime.DayOfWeek

// Снимок расписания колледжа от 22.12.2026.
internal const val BELL_SOURCE = "https://ivcollege.ru/students/timetable/ring_schedule.pdf"

internal data class BellRow(val title: String, val times: String, val number: Int? = null)

internal data class BellSchedule(val regular: List<BellRow>, val wednesday: List<BellRow>) {
    fun forDay(day: DayOfWeek) = when (day) {
        DayOfWeek.WEDNESDAY -> wednesday
        DayOfWeek.SUNDAY -> emptyList()
        else -> regular
    }
}

private val slotPattern = Regex(
    """([01]?\d|2[0-3]):([0-5]\d)\s*[-–—]\s*([01]?\d|2[0-3]):([0-5]\d)(?:\s*[-–—]\s*([1-4])\s*,\s*([1-4])\s*курс)?"""
)

private data class Slot(val start: String, val end: String, val courses: String) {
    val label get() = "$start – $end" + if (courses.isEmpty()) "" else " · $courses курсы"
}

internal fun parseBells(text: String): BellSchedule {
    val sections = text.replace(' ', ' ').split("Среда", ignoreCase = true)
    require(sections.size == 2 && sections.first().contains("Понедельник", ignoreCase = true))

    fun rows(section: String, wednesday: Boolean): List<BellRow> {
        val slots = slotPattern.findAll(section).map {
            val (h1, m1, h2, m2, a, b) = it.destructured
            Slot("${h1.padStart(2, '0')}:$m1", "${h2.padStart(2, '0')}:$m2",
                if (a.isEmpty()) "" else "$a и $b")
        }.toList()
        require(slots.size == if (wednesday) 16 else 13)
        require(slots.all { it.start < it.end })
        val chronological = if (wednesday) slots.take(6) + slots.drop(8) else slots
        require(chronological.zipWithNext().all { (a, b) -> a.end <= b.start })
        require(slots.filterIndexed { i, _ -> !wednesday || i !in 4..7 }.all { it.courses.isEmpty() })
        if (wednesday) {
            val special = slots.subList(4, 8)
            require(special.take(2).map { it.courses }.toSet() == setOf("1 и 3", "2 и 4"))
            for (i in 0..1) {
                val lesson = special[i]
                val lunch = special[i + 2]
                require(lunch == lesson.copy(courses = special[1 - i].courses))
            }
        }
        val times = slots.iterator()
        fun two() = times.next().label + "\n" + times.next().label
        return buildList {
            for (number in 1..6) {
                if (number == 3) {
                    if (wednesday) add(BellRow("Классный час / Разговоры о важном", two()))
                    add(BellRow("Обед", if (wednesday) two() else times.next().label))
                }
                add(BellRow("$number пара", two(), number))
            }
        }
    }
    return BellSchedule(rows(sections[0], false), rows(sections[1], true))
}

internal const val defaultBellText = """
РАСПИСАНИЕ ЗВОНКОВ
Понедельник, Вторник, Четверг, Пятница, Суббота
1 пара
8:30 – 9:15
9:25 – 10:10
2 пара
10:20 – 11:05
11:15 – 12:00
ОБЕД 12:00 – 12:30
3 пара
12:30 – 13:15
13:25 – 14:10
4 пара
14:20 – 15:05
15:15 – 16:00
5 пара
16:10 – 16:55
17:05 – 17:50
6 пара
18:00 – 18:45
18:55 – 19:40
Среда
1 пара
8:30 – 9:15
9:25 – 10:10
2 пара
10:20 – 11:05
11:15 – 12:00
КЛАССНЫЙ
ЧАС/РАЗГОВОРЫ О
ВАЖНОМ
12:10 – 12:40 – 1,3 курс
12:40 – 13:10 – 2,4 курс
ОБЕД
12:10 – 12:40 – 2,4 курс
12:40 – 13:10 – 1,3 курс
3 пара
13:10 – 13:55
14:05 – 14:50
4 пара
15:00 – 15:45
15:55 – 16:40
5 пара
16:50 – 17:35
17:45 – 18:30
6 пара
18:40 – 19:25
19:35 – 20:20
"""

internal val defaultBells = parseBells(defaultBellText)
