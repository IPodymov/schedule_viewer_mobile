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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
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
                    this@MainActivity.get<Reminders>()
                )
            }
            val state by model.state.collectAsStateWithLifecycle()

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

@Composable
private fun Root(state: UiState, model: PlannerModel, checkUpdates: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val start = if (state.user == null) LOGIN else SCHEDULE
    val current = entry?.toRoute<Route>()?.screen ?: start

    val scheduleScroll = rememberLazyListState()
    val newsScroll = rememberLazyListState()
    val profileScroll = rememberScrollState()

    fun go(page: Screen) {
        if (nav.currentBackStackEntry?.toRoute<Route>()?.screen == page) return
        model.dismiss()
        nav.navigate(Route(page)) {
            if (page in tabs) popUpTo(nav.graph.startDestinationId) { inclusive = true }
        }
    }

    fun back() {
        if (current == GROUPS && state.busy) model.leaveTab()
        model.dismiss()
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
                                        model.leaveTab()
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
                        page == NEWS -> model.loadNews()
                        page == BELLS && state.week == null && !state.busy -> model.refresh(SCHEDULE)
                        page == GROUPS && state.groups == null -> model.refresh(GROUPS)

                        page == SCHEDULE && state.week == null &&
                                !state.busy && state.error == null -> model.refresh(SCHEDULE)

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
                                val teacher = state.user?.teacher == true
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
                        SessionError(state.error, model::restore) {
                            if (page == REGISTER) back()
                            model.logout()
                        }
                        return@Column
                    }

                    when (page) {
                        LOGIN, REGISTER, EDIT -> AccountForm(
                            page,
                            state,
                            ::go,
                            model::dismiss
                        ) { fields, password, new, rememberLogin ->
                            model.submit(page, fields, password, new, rememberLogin, ::back)
                        }

                        SCHEDULE -> Schedule(
                            state,
                            { model.date(it) },
                            { model.refresh(page) },
                            { go(GROUPS) },
                            {
                                model.select(it)
                                go(LESSON)
                            },
                            scheduleScroll,
                            bells = { go(BELLS) },
                            profile = { go(PROFILE) }
                        )

                        NEWS -> Feed(
                            state,
                            { model.refresh(page) },
                            {
                                model.select(it)
                                go(ARTICLE)
                            },
                            newsScroll
                        )

                        else -> Secondary(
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
