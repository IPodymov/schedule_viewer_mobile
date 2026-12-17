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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.shedule_viewer.Lesson
import com.example.shedule_viewer.R
import com.example.shedule_viewer.Snapshot
import com.example.shedule_viewer.monday
import com.example.shedule_viewer.presentation.Screen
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

@Composable
fun Loading() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(gutter), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically)
    ) {
        CircularProgressIndicator()
        Caption(stringResource(R.string.loading))
    }
}

@Composable
fun ErrorPanel(code: Int, page: Screen, retry: () -> Unit) {
    val message = when (code) {
        0 -> R.string.network
        400 -> R.string.bad
        401 -> R.string.unauthorized
        403 -> if (page == Screen.EDIT) R.string.wrong else R.string.forbidden
        409 -> R.string.duplicate
        422 -> R.string.invalid
        503 -> R.string.unavailable
        else -> R.string.failure
    }
    Column(
        Modifier
            .padding(horizontal = gutter)
            .semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(stringResource(message), color = MaterialTheme.colorScheme.error)
        if (page in listOf(Screen.SCHEDULE, Screen.NEWS, Screen.GROUPS) ||
            page == Screen.LOGIN && code in listOf(0, 503, -1)
        ) {
            TextButton(onClick = retry) { Text(stringResource(R.string.retry)) }
        }
    }
}

@Composable
fun Stamp(snapshot: Snapshot<*>, retry: () -> Unit) {
    val label = when (snapshot.freshness) {
        "fresh" -> R.string.fresh
        "local" -> R.string.local_copy
        "cached" -> R.string.cached
        "partial" -> R.string.partial
        "offline" -> R.string.offline
        else -> R.string.stale
    }
    val date =
        java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.forLanguageTag("ru-RU"))
            .apply {
                timeZone = java.util.TimeZone.getTimeZone("Europe/Moscow")
            }
    Column {
        Caption(stringResource(label))
        Caption(stringResource(R.string.saved, date.format(java.util.Date(snapshot.saved))))
        if (snapshot.failure != null) TextButton(onClick = retry) { Text(stringResource(R.string.retry)) }
    }
}

@Composable
private fun CalendarBar(day: LocalDate, today: LocalDate, select: (LocalDate) -> Unit) {
    val months = stringArrayResource(R.array.months)
    val days = stringArrayResource(R.array.weekdays)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Heading("${months[day.month.ordinal]} ${day.year}")
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { select(day.shift(-7)) }) {
            Icon(Icons.Outlined.ChevronLeft, stringResource(R.string.previous))
        }
        IconButton(onClick = { select(day.shift(7)) }) {
            Icon(Icons.Outlined.ChevronRight, stringResource(R.string.next))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxOf(48.dp, maxWidth / 7)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            days.forEachIndexed { index, name ->
                val date = day.monday().shift(index)
                val selected = day == date
                val background by animateColorAsState(
                    when {
                        selected -> Green
                        date == today -> Mint
                        else -> Color.White
                    }
                )
                Column(
                    Modifier
                        .width(width)
                        .clip(control)
                        .background(background)
                        .selectable(selected) { select(date) }
                        .padding(vertical = gap),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        name,
                        color = if (selected) Color.White else Muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        date.day.toString(), color = if (selected) Color.White else Ink,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}

@Composable
fun LessonTile(lesson: Lesson, active: Boolean, click: (() -> Unit)? = null) {
    val color by animateColorAsState(if (active) Pine else Mist)
    val detail = if (active) Color.White else Muted
    Surface(
        color = color, shape = tile, contentColor = if (active) Color.White else Ink,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (click == null) Modifier else Modifier.clickable(onClick = click))
    ) {
        Column(Modifier.padding(inset), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${lesson.start} – ${lesson.end}", color = if (active) Color.White else Green,
                    style = MaterialTheme.typography.labelLarge
                )
                if (active) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        stringResource(R.string.now), Modifier
                            .background(Mint, control)
                            .padding(horizontal = gap, vertical = 4.dp), color = Pine,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            Heading(lesson.subject)
            if (lesson.teachers.isNotEmpty()) Text(
                lesson.teachers.joinToString(", "),
                style = MaterialTheme.typography.bodyMedium, color = detail
            )
            Text(
                listOfNotNull(
                    lesson.room.takeIf { it.isNotBlank() }
                        ?.let { stringResource(R.string.room, it) },
                    lesson.group, lesson.subgroup?.let { stringResource(R.string.subgroup, it) }
                ).joinToString("  ·  "),
                style = MaterialTheme.typography.bodyMedium,
                color = detail)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Schedule(
    state: UiState, select: (LocalDate) -> Unit, refresh: () -> Unit,
    groups: () -> Unit, open: (Lesson) -> Unit,
    scroll: LazyListState = rememberLazyListState()
) {
    val classes = state.plan.classes
    val user = state.user
    PullToRefreshBox(isRefreshing = state.busy && state.week != null, onRefresh = refresh) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = scroll,
            contentPadding = PaddingValues(horizontal = gutter, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val group = state.filter ?: user?.group?.takeUnless { user.teacher }
                    val name = group?.let { stringResource(R.string.group_name, it) }
                        ?: stringResource(R.string.all)
                    if (user?.teacher == true) {
                        FilledTonalButton(onClick = groups) {
                            Text(name)
                            Icon(Icons.Outlined.ExpandMore, null)
                        }
                    } else Heading(name)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { select(state.clock.date) }) { Text(stringResource(R.string.today)) }
                }
                CalendarBar(state.day, state.clock.date, select)
            }
            if (state.week != null) {
                item {
                    HorizontalDivider(Modifier.padding(vertical = gap), color = Line)
                    Caption(pluralStringResource(R.plurals.count, classes.size, classes.size))
                }
                if (classes.isEmpty()) item { Heading(stringResource(R.string.empty)) }
                items(classes) { lesson ->
                    LessonTile(lesson, lesson.current(state.clock)) { open(lesson) }
                }
                classes.map { it.source }.distinct().forEach { url ->
                    item { LinkButton(url, R.string.source) }
                }
                item { Stamp(state.week, refresh) }
            } else if (state.busy) item { Loading() }
        }
    }
}

@Preview(showBackground = true, locale = "ru")
@Composable
private fun SchedulePreview() {
    PlannerTheme { Schedule(UiState(week = Snapshot(emptyList(), 0, "fresh")), {}, {}, {}, {}) }
}
