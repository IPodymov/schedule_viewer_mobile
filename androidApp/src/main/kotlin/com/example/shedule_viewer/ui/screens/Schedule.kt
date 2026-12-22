package com.example.shedule_viewer.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.shedule_viewer.Lesson
import com.example.shedule_viewer.R
import com.example.shedule_viewer.Snapshot
import com.example.shedule_viewer.monday
import com.example.shedule_viewer.presentation.Screen.SCHEDULE
import com.example.shedule_viewer.presentation.UiState
import com.example.shedule_viewer.shift
import com.example.shedule_viewer.ui.theme.*
import kotlinx.datetime.LocalDate

@Composable
fun Caption(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = Muted)

@Composable
fun Heading(text: String) = Text(
    text, style = MaterialTheme.typography.titleMedium,
    modifier = Modifier.semantics { heading() })

private val lessonColors = listOf(
    Color(0xFF586BFF), Color(0xFFA653FF), Color(0xFFE448BC), Color(0xFFFF575E),
    Color(0xFFFF922F), Color(0xFF24BF79), Color(0xFF23BBDD)
)

@Composable
private fun LessonDots(lessons: List<Lesson>, selected: Boolean) {
    val count = lessons.size
    val label = if (count > 0) pluralStringResource(R.plurals.count, count, count) else null
    Canvas(Modifier
        .fillMaxWidth()
        .height(5.dp)
        .semantics {
            if (label != null) contentDescription = label
        }) {
        if (count == 0 || size.width <= 0f) return@Canvas
        val step = minOf(8.dp.toPx(), size.width / count)
        val radius = minOf(size.height / 2, step * 0.34f)
        val start = center.x - step * (count - 1) / 2
        lessons.forEachIndexed { index, lesson ->
            val color = lessonColors[lesson.subject.hashCode().mod(lessonColors.size)]
            drawCircle(
                color = if (selected) androidx.compose.ui.graphics.lerp(
                    color,
                    Color.White,
                    0.32f
                ) else color,
                radius = radius,
                center = Offset(start + index * step, center.y)
            )
        }
    }
}

@Composable
private fun CalendarBar(state: UiState, select: (LocalDate) -> Unit, missing: Boolean) {
    val day = state.day
    val first = day.monday()
    val today = state.clock.date
    val week = state.week
    val lessonsByDay = remember(week?.data) { week?.data.orEmpty().groupBy(Lesson::date) }
    val count = state.plan.classes.size
    val days = stringArrayResource(R.array.weekdays)
    Row(verticalAlignment = Alignment.CenterVertically) {
        MonthPicker(day, today, select, Modifier.weight(1f))
        if (day != today) {
            TextButton(
                onClick = { select(today) },
                contentPadding = PaddingValues(horizontal = 6.dp)
            ) {
                Text(stringResource(R.string.today))
            }
        } else if (state.busy && week == null) Box(Modifier.width(64.dp)) { Placeholder(1f) }
        else if (week != null) Caption(
            when {
                missing -> "Нет данных"
                week.freshness == "partial" -> "$count получено"
                count == 0 -> "Нет пар"
                else -> pluralStringResource(R.plurals.count, count, count)
            }
        )
        IconButton(onClick = { select(day.shift(-7)) }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Outlined.ChevronLeft, stringResource(R.string.previous), tint = Muted)
        }
        IconButton(onClick = { select(day.shift(7)) }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Outlined.ChevronRight, stringResource(R.string.next), tint = Muted)
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 8.dp)
    ) {
        days.forEachIndexed { index, name ->
            val date = first.shift(index)
            val selected = day == date
            val color by animateColorAsState(if (selected) Green else Color.White)
            Column(
                Modifier
                    .weight(1f)
                    .clip(tile)
                    .background(color)
                    .then(if (date == today) Modifier.border(1.dp, Green, tile) else Modifier)
                    .selectable(selected) { select(date) }
                    .heightIn(min = 68.dp)
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    name,
                    color = if (selected) Mint else Muted,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    date.day.toString(), color = if (selected) Color.White else Ink,
                    style = MaterialTheme.typography.titleLarge
                )
                LessonDots(lessonsByDay[date].orEmpty(), selected)
            }
        }
    }
}

@Composable
fun LessonTile(lesson: Lesson, active: Boolean, showGroup: Boolean, click: () -> Unit) {
    Surface(
        onClick = click, shape = tile, color = if (active) Pine else Mist,
        contentColor = if (active) Color.White else Ink, modifier = Modifier.fillMaxWidth()
    ) {
        Box {
            if (active) Ornament(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(26.dp, 12.dp), Mint
            )
            Column(Modifier.padding(inset, gap), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(inset)
                ) {
                    Text(
                        lesson.timeLabel,
                        style = MaterialTheme.typography.labelLarge
                    )
                    if (active) Badge(stringResource(R.string.now), Lime)
                }
                Text(lesson.subject, style = MaterialTheme.typography.titleLarge)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val details = lesson.teachers + listOfNotNull(
                        lesson.group.takeIf { showGroup },
                        lesson.subgroup?.let { stringResource(R.string.subgroup, it) })
                    Text(
                        details.joinToString(" · "),
                        Modifier.weight(1f),
                        color = if (active) Mint else Muted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (lesson.room.isNotBlank()) {
                        val room = if (lesson.room.first()
                                .isDigit()
                        ) "ауд. ${lesson.room}" else lesson.room
                        Box(Modifier.widthIn(max = 146.dp)) {
                            Badge(
                                room,
                                if (active) Color.White else Line
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekNotice(week: Snapshot<*>) {
    when {
        week.freshness == "partial" -> Notice(
            Icons.Outlined.WarningAmber, "Получена только часть расписания",
            "Остальные данные пока недоступны"
        )

        else -> Notice(
            Icons.Outlined.Schedule,
            "Данные могут быть устаревшими",
            "Последняя сохранённая версия"
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Schedule(
    state: UiState,
    select: (LocalDate) -> Unit,
    refresh: () -> Unit,
    groups: () -> Unit,
    open: (Lesson) -> Unit,
    scroll: LazyListState = rememberLazyListState(),
    profile: () -> Unit = {}
) {
    val week = state.week
    val classes = state.plan.classes
    val day = state.day
    val today = state.clock.date
    val failure = state.error ?: week?.failure
    val missing = week?.coveredDays?.contains(day) == false && classes.isEmpty()
    val warning = week?.freshness in listOf("partial", "stale")
    var slow by remember(day.monday(), state.busy) { mutableStateOf(false) }
    LaunchedEffect(day.monday(), state.busy) {
        if (state.busy) {
            kotlinx.coroutines.delay(3000)
            slow = true
        }
    }
    val complete =
        day == today && !warning && classes.isNotEmpty() && classes.all { it.finished(state.clock.time) }
    var expanded by remember(day) { mutableStateOf(false) }
    val next = classes.firstOrNull { it.start?.let { start -> start > state.clock.time } == true }
    val pause =
        day == today && !warning && next != null && classes.any { it.finished(state.clock.time) } &&
                classes.none { it.current(state.clock) }
    PullToRefreshBox(isRefreshing = state.busy, onRefresh = refresh, indicator = {}) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = scroll,
            contentPadding = PaddingValues(horizontal = gutter),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            item { Column { CalendarBar(state, select, missing) } }
            if (state.busy && week == null) {
                if (slow) item {
                    Notice(
                        Icons.Outlined.Schedule,
                        "Загрузка занимает больше времени",
                        "Пытаемся получить расписание",
                        false
                    )
                }
                items(4) { Skeleton() }
                return@LazyColumn
            }
            if (week == null) {
                if (failure == null && state.user != null && state.filter == null) item {
                    StatePanel(
                        Icons.Outlined.Person,
                        stringResource(R.string.no_groups),
                        "Обновите список групп или проверьте данные профиля.",
                        stringResource(R.string.retry),
                        refresh
                    )
                }
                if (failure != null) item {
                    Column(
                        Modifier
                            .fillParentMaxHeight(.67f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center
                    ) {
                        when (failure) {
                            400 -> UnavailableDate { select(today) }
                            403 -> {
                                val teacher = state.user?.canFilterGroups == true
                                StatePanel(
                                    Icons.Outlined.Lock,
                                    "Группа недоступна",
                                    "У вашей учётной записи нет доступа к этому расписанию.",
                                    if (teacher) "Выбрать группу" else "Перейти в профиль",
                                    if (teacher) groups else profile
                                )
                                if (teacher) TextButton(
                                    onClick = profile,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Перейти в профиль")
                                }
                            }

                            else -> ErrorPanel(failure, SCHEDULE, retry = refresh)
                        }
                    }
                }
                return@LazyColumn
            }
            if (state.busy) item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Mint, control)
                        .padding(inset, gap),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        "Обновляем расписание…",
                        color = Green,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            } else if (warning) item { WeekNotice(week) }
            if (classes.isEmpty() && !warning && !state.busy) item {
                Column(
                    Modifier
                        .fillParentMaxHeight(.74f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center
                ) {
                    val nextDate = week.data.firstOrNull { it.date > day }?.date
                    when {
                        missing -> UnavailableDate { select(today) }
                        week.data.isEmpty() && week.coveredDays?.size == 7 ->
                            StatePanel(
                                Icons.Outlined.EventAvailable,
                                "Свободная неделя",
                                "На этой неделе нет занятий.",
                                "Следующая неделя",
                                { select(day.monday().shift(7)) },
                                festive = true
                            )

                        else -> StatePanel(
                            Icons.Outlined.EventAvailable, "Занятий нет",
                            "На выбранный день пары не запланированы.",
                            if (nextDate != null) "Следующий учебный день" else "К следующей неделе",
                            { select(nextDate ?: day.monday().shift(7)) }, festive = true
                        )
                    }
                }
            }
            if (complete) {
                item {
                    StatePanel(
                        Icons.Outlined.NightsStay, "Все пары закончились",
                        "На сегодня занятий больше нет.\nХорошего вечера!", "К следующему дню",
                        { select(day.shift(1)) }, Modifier.fillParentMaxHeight(.6f), festive = true
                    )
                }
                item {
                    MenuRow(
                        Icons.Outlined.Check,
                        "Прошедшие занятия · ${classes.size}"
                    ) { expanded = !expanded }
                }
            }
            if (pause && next != null) item {
                val minutes =
                    (requireNotNull(next.start).toSecondOfDay() - state.clock.time.toSecondOfDay() + 59) / 60
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Pine, tile)
                        .padding(gutter),
                    verticalArrangement = Arrangement.spacedBy(gap)
                ) {
                    Text("Сейчас перерыв", color = Mint)
                    Text(
                        "До пары $minutes мин",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text("Далее · ${next.subject}", color = Mint)
                }
            }
            if (!complete || expanded) {
                val ordered =
                    if (pause) classes.sortedBy { it.finished(state.clock.time) } else classes
                val finished = ordered.indexOfFirst { it.finished(state.clock.time) }
                itemsIndexed(ordered) { index, lesson ->
                    if (pause && index == finished) Heading("Завершённые занятия")
                    LessonTile(
                        lesson,
                        lesson.current(state.clock),
                        state.user?.canFilterGroups == true
                    ) { open(lesson) }
                }
            }
            if (warning && !state.busy) item {
                TextButton(
                    onClick = refresh,
                    shape = control,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Mist, control)
                        .heightIn(min = 54.dp)
                ) {
                    Text(if (week.freshness == "stale") "Обновить" else "Повторить загрузку")
                }
            }
            item { Spacer(Modifier.height(gap)) }
        }
    }
}

@Composable
private fun UnavailableDate(today: () -> Unit) {
    StatePanel(
        Icons.Outlined.EventNote, "Нет данных на эту дату",
        "Расписание на выбранную дату сейчас недоступно.", "К текущей неделе", today
    )
}
