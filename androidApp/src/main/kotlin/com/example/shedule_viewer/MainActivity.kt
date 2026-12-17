package com.example.shedule_viewer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
                        Loading()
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
    SCHEDULE to Icons.Outlined.CalendarToday,
    NEWS to Icons.Outlined.Newspaper,
    MESSAGES to Icons.Outlined.ChatBubbleOutline,
    PROFILE to Icons.Outlined.Person
)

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
                                unselectedIconColor = Muted
                            )
                        )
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
            composable<Route> { destination ->
                val page = destination.toRoute<Route>().screen

                LaunchedEffect(page) {
                    when {
                        page == NEWS -> model.loadNews()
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
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = gutter, vertical = gap),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (page !in tabs && page != LOGIN) {
                            IconButton(onClick = ::back, enabled = !state.busy || page == GROUPS) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ArrowBack,
                                    stringResource(R.string.back)
                                )
                            }
                        }

                        Text(
                            stringResource(if (page == LOGIN) R.string.app_name else page.label),
                            Modifier.weight(1f),
                            style = if (page in tabs) {
                                MaterialTheme.typography.headlineLarge
                            } else {
                                MaterialTheme.typography.headlineSmall
                            }
                        )

                        if (page == SCHEDULE) {
                            IconButton(
                                enabled = state.week != null,
                                onClick = { go(BELLS) }
                            ) {
                                Icon(
                                    Icons.Outlined.AccessTime,
                                    stringResource(R.string.bells),
                                    tint = Green
                                )
                            }
                        }
                    }

                    state.error?.let { code ->
                        ErrorPanel(code, page) {
                            if (state.user == null) model.restore() else model.refresh(page)
                        }
                    }

                    when (page) {
                        LOGIN, REGISTER, EDIT -> AccountForm(
                            page,
                            state,
                            ::go
                        ) { fields, password, new ->
                            model.submit(page, fields, password, new, ::back)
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
                            scheduleScroll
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
                            ::back,
                            profileScroll,
                            checkUpdates
                        )
                    }
                }
            }
        }
    }
}
