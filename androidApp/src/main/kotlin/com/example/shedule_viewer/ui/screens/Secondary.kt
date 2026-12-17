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
private fun Story(item: Article, full: Boolean) {
    if (!item.image.isNullOrBlank()) {
        var failed by remember(item.image) { mutableStateOf(false) }
        if (!failed) AsyncImage(
            item.image, null, Modifier
                .fillMaxWidth()
                .aspectRatio(1.85f)
                .clip(control),
            contentScale = ContentScale.Crop, onError = { failed = true }
        )
    }
    Caption(item.date)
    Heading(item.title)
    Text(
        item.text,
        style = MaterialTheme.typography.bodyLarge,
        maxLines = if (full) Int.MAX_VALUE else 3,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
    )
    if (full) LinkButton(item.url, R.string.original)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Feed(
    state: UiState, refresh: () -> Unit, open: (Article) -> Unit,
    scroll: LazyListState = rememberLazyListState()
) {
    state.newsError?.let { ErrorPanel(it, NEWS, refresh) }
    PullToRefreshBox(isRefreshing = state.newsLoading && state.news != null, onRefresh = refresh) {
        LazyColumn(
            Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(gutter),
            verticalArrangement = Arrangement.spacedBy(inset)
        ) {
            if (state.newsLoading && state.news == null) item { Loading() }
            state.news?.let { news ->
                item { Stamp(news, refresh) }
                if (news.data.isEmpty()) item { Caption(stringResource(R.string.no_news)) }
                items(news.data) { story ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(tile)
                            .background(Mist)
                            .clickable { open(story) }
                            .padding(inset), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Story(story, false)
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.alerts), Modifier.weight(1f))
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
private fun Messages() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(inset)
    ) {
        Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(56.dp), tint = Green)
        Heading(stringResource(R.string.coming))
    }
}

@Composable
fun Secondary(
    page: Screen, state: UiState, model: PlannerModel, go: (Screen) -> Unit, back: () -> Unit,
    profileScroll: ScrollState, checkUpdates: () -> Unit
) {
    if (page == GROUPS) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(gutter)) {
            if (state.busy) item { Loading() }
            state.groups?.let { list ->
                if (list.isEmpty()) item { Caption(stringResource(R.string.no_groups)) }
                items(listOf<String?>(null) + list) { group ->
                    ListItem(onClick = {
                        back()
                        model.date(state.day, group)
                    }) {
                        Text(group ?: stringResource(R.string.all))
                    }
                }
            }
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
        when (page) {
            LESSON -> state.lesson?.let {
                Caption(it.date.toString())
                LessonTile(it, it.current(state.clock))
                LinkButton(it.source, R.string.source)
            }

            BELLS -> {
                Caption(state.day.toString())
                if (state.busy) Loading()
                else if (state.week != null && state.plan.bells.isEmpty()) Caption(stringResource(R.string.empty))
                state.plan.bells.forEach { (start, end) ->
                    Heading("$start – $end")
                    HorizontalDivider(color = Line)
                }
            }

            ARTICLE -> state.article?.let { Story(it, true) }
            MESSAGES -> Messages()
            PROFILE -> state.user?.let { user ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Mist, tile)
                        .padding(gutter),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Heading("${user.last} ${user.first} ${user.middle}")
                    Caption(user.email)
                    if (state.profileOffline) Caption(stringResource(R.string.offline))
                    Caption(stringResource(if (user.teacher) R.string.teacher else R.string.student))
                    if (user.group.isNotBlank()) Text(
                        stringResource(
                            R.string.group_name,
                            user.group
                        ), color = Green
                    )
                }
                listOf(EDIT, SETTINGS, ABOUT).forEach { target ->
                    ListItem(
                        onClick = { go(target) },
                        enabled = !state.busy,
                        trailingContent = { Icon(Icons.Outlined.ChevronRight, null) }
                    ) {
                        Text(stringResource(target.label))
                    }
                }
                OutlinedButton(onClick = model::logout, enabled = !state.busy) {
                    Text(stringResource(R.string.logout))
                }
            }

            SETTINGS -> Settings(state, model::toggle)
            ABOUT -> {
                Heading(stringResource(R.string.app_name))
                Caption(stringResource(R.string.college))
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
