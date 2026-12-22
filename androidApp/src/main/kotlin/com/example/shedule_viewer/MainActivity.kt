package com.example.shedule_viewer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import kotlinx.datetime.LocalDate
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.*
import androidx.navigation.toRoute
import com.example.shedule_viewer.presentation.PlannerModel
import com.example.shedule_viewer.presentation.Reminders
import com.example.shedule_viewer.presentation.Screen
import com.example.shedule_viewer.presentation.Screen.*
import com.example.shedule_viewer.presentation.UiState
import com.example.shedule_viewer.presentation.label
import com.example.shedule_viewer.ui.screens.*
import com.example.shedule_viewer.ui.theme.*
import com.example.shedule_viewer.update.AppUpdates
import kotlinx.serialization.Serializable
import org.koin.android.ext.android.get

class MainActivity : ComponentActivity() {
    private val updates by lazy { ViewModelProvider(this)[AppUpdates::class.java] }

    override fun onResume() {
        super.onResume()
        updates.checkNow(manual = false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val model = viewModel<PlannerModel> {
                PlannerModel(
                    this@MainActivity.get<Repository>(),
                    this@MainActivity.get<Reminders>(),
                    bellStore = this@MainActivity.get()
                )
            }
            val state by model.state.collectAsStateWithLifecycle()
            LaunchedEffect(model) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    while (true) {
                        model.syncBells()
                        delay(15 * 60_000L)
                    }
                }
            }

            PlannerTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (state.restoring) {
                        Launch()
                    } else {
                        key(state.user != null) {
                            Root(state, model) { updates.checkNow() }
                        }
                    }

                    updates.Dialog()
                }
            }
        }
    }
}

@Serializable
data class Route(val screen: Screen)

private val tabs = linkedMapOf(
    SCHEDULE to Icons.Outlined.EventNote,
    NEWS to Icons.Outlined.Newspaper,
    MESSAGES to Icons.Outlined.Sms,
    PROFILE to Icons.Outlined.Person
)

private val tabMotion = tween<IntOffset>(durationMillis = 280, easing = FastOutSlowInEasing)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabDirection(): SlideDirection? {
    val from = tabs.keys.indexOf(initialState.toRoute<Route>().screen)
    val to = tabs.keys.indexOf(targetState.toRoute<Route>().screen)
    if (from < 0 || to < 0 || from == to) return null
    return if (to > from) SlideDirection.Start else SlideDirection.End
}

internal fun NavGraphBuilder.plannerScreens(content: @Composable (Screen) -> Unit) {
    composable<Route>(
        enterTransition = { tabDirection()?.let { slideIntoContainer(it, tabMotion) } },
        exitTransition = { tabDirection()?.let { slideOutOfContainer(it, tabMotion) } }
    ) { destination ->
        content(destination.toRoute<Route>().screen)
    }
}

@Suppress("LongParameterList", "CyclomaticComplexMethod", "LongMethod")
@Composable
private fun Root(
    state: UiState,
    checkUpdates: () -> Unit,
    onDismiss: () -> Unit = {},
    onLeaveTab: () -> Unit = {},
    onLoadNews: () -> Unit = {},
    onRefresh: (Screen) -> Unit = {},
    onDate: (LocalDate) -> Unit = {},
    onSelectLesson: (Lesson) -> Unit = {},
    onSelectArticle: (Article) -> Unit = {},
    onRestore: () -> Unit = {},
    onLogout: () -> Unit = {},
    onSubmit: (Screen, Fields, String, String, () -> Unit) -> Unit = { _, _, _, _, _ -> },
    model: PlannerModel? = null
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val start = if (state.user == null) LOGIN else SCHEDULE
    val current = entry?.toRoute<Route>()?.screen ?: start

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(current, model, lifecycle) {
        if (current == SCHEDULE && model != null) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    model.refreshWeekIfNeeded()
                    delay(60_000L)
                }
            }
        }
    }

    val scheduleScroll = rememberLazyListState()
    val newsScroll = rememberLazyListState()
    val profileScroll = rememberScrollState()

    fun go(page: Screen) {
        if (nav.currentBackStackEntry?.toRoute<Route>()?.screen == page) return
        onDismiss()
        nav.navigate(Route(page)) {
            if (page in tabs) popUpTo(nav.graph.startDestinationId) { inclusive = true }
        }
    }

    fun back() {
        if (current == GROUPS && state.busy) onLeaveTab()
        onDismiss()
        nav.popBackStack()
    }

    Scaffold(
        bottomBar = {
            if (current in tabs) {
                Column {
                    HorizontalDivider(color = Line)
                    NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
                        tabs.forEach { (page, icon) ->
                            NavigationBarItem(
                                selected = page == current,
                                onClick = {
                                    if (page != current) {
                                        onLeaveTab()
                                        go(page)
                                    }
                                },
                                icon = { Icon(icon, null) },
                                label = {
                                    Text(
                                        stringResource(page.label),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Green,
                                    selectedTextColor = Green,
                                    unselectedIconColor = Muted,
                                    unselectedTextColor = Muted
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            nav,
            startDestination = Route(start),
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            plannerScreens { page ->
                LaunchedEffect(page) {
                    when {
                        page == NEWS -> onLoadNews()
                        page == GROUPS && state.groups == null -> onRefresh(GROUPS)

                        page == SCHEDULE && state.week == null &&
                                !state.busy && state.error == null -> onRefresh(SCHEDULE)

                        page == LESSON && state.lesson == null ||
                                page == ARTICLE && state.article == null -> back()
                    }
                }

                BackHandler(enabled = page !in tabs && page != LOGIN) {
                    if (!state.busy || page == GROUPS) back()
                }

                Column(
                    Modifier
                        .wrapContentWidth()
                        .widthIn(max = 720.dp)
                        .fillMaxSize()
                ) {
                    if (page in tabs || state.retrySession) {
                        Row(Modifier.fillMaxWidth().padding(gutter, inset),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(if (state.retrySession) R.string.profile else page.label),
                                Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
                            if (page == SCHEDULE) {
                                val teacher = state.user?.canFilterGroups == true
                                val group = state.filter ?: state.user?.group?.takeIf { !teacher && it.isNotBlank() }
                                Box(Modifier.widthIn(max = 140.dp).then(
                                    if (teacher) Modifier.clickable { go(GROUPS) } else Modifier
                                )) { Badge(group ?: stringResource(R.string.all)) }
                            }
                        }
                    } else if (page != LOGIN) {
                        Row(Modifier.fillMaxWidth().padding(12.dp, 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = ::back, enabled = !state.busy || page == GROUPS,
                                modifier = Modifier.background(Mist, CircleShape)) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back))
                            }
                            Text(stringResource(if (page == ARTICLE) R.string.news else page.label),
                                Modifier.weight(1f), textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(48.dp))
                        }
                    }

                    if (state.retrySession && state.error != null) {
                        SessionError(state.error, onRestore) {
                            if (page == REGISTER) back()
                            onLogout()
                        }
                        return@Column
                    }

                    when (page) {
                        LOGIN, REGISTER, EDIT -> AccountForm(
                            page,
                            state,
                            ::go,
                            onDismiss
                        ) { fields, password, new ->
                            onSubmit(page, fields, password, new, ::back)
                        }

                        SCHEDULE -> Schedule(
                            state,
                            { onDate(it) },
                            { onRefresh(page) },
                            { go(GROUPS) },
                            {
                                onSelectLesson(it)
                                go(LESSON)
                            },
                            scheduleScroll,
                            bells = { go(BELLS) },
                            profile = { go(PROFILE) }
                        )

                        NEWS -> Feed(
                            state,
                            { onRefresh(page) },
                            {
                                onSelectArticle(it)
                                go(ARTICLE)
                            },
                            newsScroll
                        )

                        else -> {
                            if (model != null) {
                                Secondary(
                                    page,
                                    state,
                                    model,
                                    ::go,
                                    profileScroll,
                                    checkUpdates
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Root(state: UiState, model: PlannerModel, checkUpdates: () -> Unit) {
    Root(
        state = state,
        checkUpdates = checkUpdates,
        onDismiss = model::dismiss,
        onLeaveTab = model::leaveTab,
        onLoadNews = model::loadNews,
        onRefresh = model::refresh,
        onDate = model::date,
        onSelectLesson = model::select,
        onSelectArticle = model::select,
        onRestore = model::restore,
        onLogout = model::logout,
        onSubmit = model::submit,
        model = model
    )
}

@Suppress("UnusedPrivateMember")
@Preview(showBackground = true)
@Composable
private fun RootPreview() {
    PlannerTheme {
        Root(
            state = UiState(restoring = false, user = null),
            checkUpdates = {}
        )
    }
}
