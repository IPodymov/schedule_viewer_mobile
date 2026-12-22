package com.example.shedule_viewer.ui.screens

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.shedule_viewer.presentation.BELL_SOURCE
import kotlinx.datetime.DayOfWeek
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.shedule_viewer.Article
import com.example.shedule_viewer.R
import com.example.shedule_viewer.Snapshot
import com.example.shedule_viewer.presentation.PlannerModel
import com.example.shedule_viewer.presentation.Screen
import com.example.shedule_viewer.presentation.Screen.*
import com.example.shedule_viewer.presentation.UiState
import com.example.shedule_viewer.presentation.label
import com.example.shedule_viewer.ui.theme.*

@Composable
fun LinkButton(url: String, label: Int) {
    val context = LocalContext.current
    TextButton(onClick = {
        runCatching {
            val uri = Uri.parse(url)
            require(uri.scheme in listOf("https", "http"))
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        }.onFailure { Toast.makeText(context, R.string.no_browser, Toast.LENGTH_SHORT).show() }
    }) { Text(stringResource(label)) }
}

@Composable
private fun Story(item: Article, index: Int) {
    var failed by remember(item.image) { mutableStateOf(false) }
    if (!item.image.isNullOrBlank() && !failed) {
        AsyncImage(
            item.image, null, Modifier
                .fillMaxWidth()
                .aspectRatio(2.15f)
                .clip(tile),
            contentScale = ContentScale.Crop, onError = { failed = true })
    } else {
        val colors = listOf(Mint, Color(0xFFE5EDFF), Color(0xFFFCE7DA), Color(0xFFEDE7FF))
        Box(
            Modifier
                .fillMaxWidth()
                .background(colors[index.coerceAtLeast(0) % colors.size], tile)
                .height(164.dp), contentAlignment = Alignment.Center
        ) { Ornament(color = Ink) }
    }
    Caption(item.displayDate())
    Text(item.title, style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(gutter))
    Text(item.text, style = MaterialTheme.typography.bodyLarge)
    LinkButton(item.url, R.string.original)
}

private fun Article.displayDate(pattern: String = "d MMMM") =
    runCatching { kotlinx.datetime.LocalDate.parse(date).format(pattern) }.getOrDefault(date)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Feed(
    state: UiState, refresh: () -> Unit, open: (Article) -> Unit,
    scroll: LazyListState = rememberLazyListState()
) {
    PullToRefreshBox(isRefreshing = state.newsLoading && state.news != null, onRefresh = refresh) {
        LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(gutter)) {
            val news = state.news
            if (state.newsLoading && news == null) {
                item { Skeleton(hero = true) }
                items(3) { Skeleton(plain = true); HorizontalDivider(color = Line) }
            }
            state.newsError?.let { code ->
                item {
                    Column(
                        Modifier
                            .fillParentMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center
                    ) { ErrorPanel(code, NEWS, retry = refresh) }
                }
            }
            if (news != null) {
                if (news.data.isEmpty()) item {
                    StatePanel(
                        Icons.Outlined.Newspaper,
                        "Пока нет новостей",
                        "Новые объявления колледжа появятся здесь.",
                        modifier = Modifier.fillParentMaxHeight(.85f)
                    )
                }
                itemsIndexed(news.data) { index, story ->
                    if (index == 0) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(tile)
                                .background(Pine)
                                .clickable { open(story) }) {
                            Ornament(Modifier
                                .align(Alignment.TopEnd)
                                .offset(14.dp, (-18).dp), Mint)
                            Column(
                                Modifier.padding(gutter),
                                verticalArrangement = Arrangement.spacedBy(24.dp)
                            ) {
                                Badge(story.displayDate("d MMM"), Lime)
                                Text(
                                    story.title,
                                    color = Color.White,
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                Text(
                                    story.displayDate(),
                                    color = Mint,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    } else {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { open(story) }
                                .padding(vertical = 24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Caption(story.displayDate())
                                Text(story.title, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    story.text,
                                    color = Muted,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.Outlined.ChevronRight, null, tint = Muted)
                        }
                        HorizontalDivider(color = Line)
                    }
                }
            }
        }
    }
}

@Composable
private fun Settings(state: UiState, toggle: (Boolean) -> Unit) {
    val context = LocalContext.current
    val allowed =
        context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (it) toggle(true)
            else Toast.makeText(context, R.string.permission, Toast.LENGTH_LONG).show()
        }
    Row(
        Modifier
            .fillMaxWidth()
            .background(Mist, control)
            .padding(inset, 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.settings),
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium
        )
        Switch(checked = state.alerts, enabled = !state.busy, onCheckedChange = {
            if (it && !allowed && Build.VERSION.SDK_INT >= 33) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else toggle(it)
        })
    }
    if (!allowed && state.alerts) Caption(stringResource(R.string.permission))
    Caption(stringResource(R.string.timing))
}

@Composable
private fun Groups(state: UiState, model: PlannerModel, showSchedule: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Column(Modifier
        .fillMaxSize()
        .padding(gutter)) {
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Номер группы") }, shape = control,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = Color.Transparent,
                focusedContainerColor = Mist, unfocusedContainerColor = Mist
            )
        )
        Spacer(Modifier.height(gutter))
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            if (state.busy) items(7) {
                Row(Modifier
                    .fillMaxWidth()
                    .background(Mist, control)
                    .padding(gutter)) {
                    Placeholder(.36f)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.width(24.dp)) { Placeholder(1f) }
                }
            }
            state.error?.let { code ->
                item {
                    Column(
                        Modifier
                            .fillParentMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center
                    ) {
                        ErrorPanel(code, GROUPS, retry = { model.refresh(GROUPS) })
                    }
                }
            }
            state.groups?.let { list ->
                val filtered = list.filter { it.group.contains(query.trim(), ignoreCase = true) }
                if (filtered.isEmpty()) item { Caption(stringResource(R.string.no_groups)) }
                val options = if (query.isBlank()) listOf<com.example.shedule_viewer.GroupOption?>(null) + filtered else filtered
                items(options) { group ->
                    MenuRow(Icons.Outlined.Person, group?.group ?: stringResource(R.string.all),
                        group?.suggestedDate?.format("d MMM yyyy")) {
                        showSchedule()
                        model.date(group?.suggestedDate ?: state.day, group?.group)
                    }
                }
            }
        }
    }
}

@Composable
fun Secondary(
    page: Screen, state: UiState, model: PlannerModel, go: (Screen) -> Unit,
    profileScroll: ScrollState, checkUpdates: () -> Unit
) {
    if (page == GROUPS) return Groups(state, model) { go(SCHEDULE) }
    if (page == MESSAGES) {
        StatePanel(
            Icons.Outlined.Sms, stringResource(R.string.coming),
            "Обмен сообщениями станет доступен в будущей версии.",
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(gutter)
        )
        return
    }
    if (page == PROFILE && state.busy) {
        Column(Modifier.padding(gutter), verticalArrangement = Arrangement.spacedBy(gutter)) {
            Skeleton(hero = true)
            repeat(2) {
                Placeholder(.32f)
                repeat(2) {
                    Box(
                        Modifier
                            .background(Mist, control)
                            .fillMaxWidth()
                            .padding(gutter)
                    ) { Placeholder(.6f) }
                }
            }
        }
        return
    }
    if (page == PROFILE && state.error != null) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(gutter),
            verticalArrangement = Arrangement.Center
        ) {
            ErrorPanel(state.error, PROFILE, retry = { model.refresh(PROFILE) })
        }
        return
    }
    val scroll = if (page == PROFILE) profileScroll else rememberScrollState()
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(gutter),
        verticalArrangement = Arrangement.spacedBy(inset)
    ) {
        if (page != BELLS) state.error?.let { ErrorPanel(it, page, compact = true) }
        when (page) {
            LESSON -> state.lesson?.let { lesson ->
                val number = state.plan.bells.indexOf(lesson.start to lesson.end) + 1
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    if (number > 0) Badge("$number пара", Mint, Green)
                    Caption(lesson.date.format("EEEE, d MMMM").replaceFirstChar { it.uppercase() })
                }
                Text(lesson.subject, style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(gap))
                MenuRow(Icons.Outlined.Schedule, "Время", lesson.timeLabel)
                MenuRow(Icons.Outlined.LocationOn, "Аудитория", lesson.room.ifBlank { "—" })
                MenuRow(Icons.Outlined.Person, "Группа", lesson.group)
                lesson.subgroup?.let { Caption(stringResource(R.string.subgroup, it)) }
                Spacer(Modifier.height(gap))
                Text("Преподаватель", style = MaterialTheme.typography.titleLarge)
                Text(lesson.teachers.joinToString(", ").ifBlank { "—" }, color = Muted)
                Spacer(Modifier.height(48.dp))
                MenuRow(Icons.Outlined.Schedule, stringResource(R.string.bells)) { go(BELLS) }
                if (lesson.source.isNotBlank()) LinkButton(lesson.source, R.string.source)
            }

            BELLS -> Bells(state, model)
            ARTICLE -> state.article?.let { Story(it, state.news?.data?.indexOf(it) ?: 0) }
            PROFILE -> state.user?.let { user ->
                Box(Modifier
                    .fillMaxWidth()
                    .clip(tile)
                    .background(Pine)) {
                    Ornament(Modifier
                        .align(Alignment.BottomEnd)
                        .offset(14.dp, (-12).dp), Mint)
                    Column(
                        Modifier.padding(inset),
                        verticalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        val role =
                            if (user.admin) "Администратор" else stringResource(if (user.teacher) R.string.teacher else R.string.student)
                        Badge(user.group.ifBlank { role }, Lime)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${user.first} ${user.last}",
                            color = Color.White,
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(role, color = Mint, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Учёба", style = MaterialTheme.typography.titleLarge)
                if (user.canFilterGroups) MenuRow(Icons.Outlined.Person, "Выбор группы", state.filter) {
                    go(
                        GROUPS
                    )
                }
                else MenuRow(Icons.Outlined.Person, "Моя группа", user.group)
                MenuRow(Icons.Outlined.Schedule, stringResource(R.string.bells)) { go(BELLS) }
                Spacer(Modifier.height(8.dp))
                Text("Настройки", style = MaterialTheme.typography.titleLarge)
                MenuRow(Icons.Outlined.Notifications, stringResource(R.string.settings)) {
                    go(
                        SETTINGS
                    )
                }
                MenuRow(Icons.Outlined.Sms, stringResource(R.string.about)) { go(ABOUT) }
                MenuRow(Icons.Outlined.Edit, stringResource(R.string.edit)) { go(EDIT) }
                Caption(user.email)
                OutlinedButton(onClick = model::logout) { Text(stringResource(R.string.logout)) }
            }

            SETTINGS -> Settings(state, model::toggle)
            ABOUT -> {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(gutter)
                ) {
                    Ornament()
                    Text(
                        "Расписание занятий\nв колледже",
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center
                    )
                    Caption(state.user?.group?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.college))
                }
                Caption(
                    stringResource(
                        R.string.version,
                        com.example.shedule_viewer.BuildConfig.VERSION_NAME
                    )
                )
                OutlinedButton(onClick = checkUpdates) { Text(stringResource(R.string.update_check)) }
            }

            else -> Unit
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NewsPreview() {
    PlannerTheme { Feed(UiState(news = Snapshot(emptyList(), 0, "offline")), {}, {}) }
}

@Composable
private fun Bells(state: UiState, model: PlannerModel) {
    val schedule by model.bells.collectAsState()
    val day = state.day.dayOfWeek
    var selected by rememberSaveable(day) { mutableStateOf(day) }
    val rows = schedule.forDay(selected)
    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
        FilterChip(
            selected = selected != DayOfWeek.WEDNESDAY && selected != DayOfWeek.SUNDAY,
            onClick = { selected = DayOfWeek.MONDAY },
            label = { Text("Пн, Вт, Чт, Пт, Сб") }
        )
        FilterChip(
            selected = selected == DayOfWeek.WEDNESDAY,
            onClick = { selected = DayOfWeek.WEDNESDAY },
            label = { Text("Среда") }
        )
    }
    if (rows.isEmpty()) Caption("Для воскресенья колледж не опубликовал расписание звонков.")
    rows.forEach { row ->
        if (row.number != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Mist, control)
                    .padding(inset),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Heading(row.title)
                Text(row.times, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Mint, control)
                    .padding(inset),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Heading(row.title)
                Text(row.times, color = Pine, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    LinkButton(BELL_SOURCE, R.string.source)
}
