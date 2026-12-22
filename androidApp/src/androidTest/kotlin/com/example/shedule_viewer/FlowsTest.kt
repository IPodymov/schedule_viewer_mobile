package com.example.shedule_viewer

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.example.shedule_viewer.presentation.Screen
import com.example.shedule_viewer.presentation.UiState
import com.example.shedule_viewer.ui.screens.AccountForm
import com.example.shedule_viewer.ui.screens.Schedule
import com.example.shedule_viewer.ui.screens.Feed
import com.example.shedule_viewer.ui.theme.PlannerTheme
import kotlinx.datetime.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FlowsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun loginSubmitsFields() {
        var submitted = ""
        var password = ""
        compose.setContent {
            PlannerTheme {
                AccountForm(Screen.LOGIN, UiState(), {}) { fields, value, _ ->
                    submitted = fields.email
                    password = value
                }
            }
        }
        val inputs = compose.onAllNodes(hasSetTextAction())
        inputs[0].performTextInput("test@example.org")
        inputs[1].performTextInput("test")
        compose.onNodeWithText("Оставаться в аккаунте").assertDoesNotExist()
        compose.onNodeWithContentDescription("Показать пароль").performClick()
        compose.onNodeWithContentDescription("Скрыть пароль").performClick()
        compose.onNodeWithContentDescription("Показать пароль").assertExists()
        compose.onNodeWithText("Войти").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals("test@example.org", submitted)
            assertEquals("test", password)
        }
    }

    @Test fun incompleteRegistrationDoesNotSubmit() {
        compose.setContent {
            PlannerTheme {
                AccountForm(Screen.REGISTER, UiState(), {}) { _, _, _ -> error("Unexpected submission") }
            }
        }
        compose.onNodeWithText("Создать аккаунт").performScrollTo().performClick()
        compose.onNodeWithText("Проверьте заполнение полей и формат данных").assertExists()
    }

    @Test fun currentLessonOpensWithoutFetching() {
        val clock = LocalDateTime(2026, 12, 14, 9, 20)
        val item = Lesson(clock.date, LocalTime(9, 0), LocalTime(10, 30),
            "Практика", listOf(), "", "", null, "")
        val state = UiState(clock = clock, week = Snapshot(listOf(item), 0, "fresh"))
        var selected: Lesson? = null
        compose.setContent {
            PlannerTheme { Schedule(state, {}, {}, {}, { selected = it }) }
        }
        compose.onNodeWithText("Сейчас").assertExists()
        compose.onNodeWithText("Практика").performClick()
        compose.runOnIdle { assertEquals(item, selected) }
    }

    @Test fun networkRetryResubmitsEnteredCredentials() {
        var attempts = 0
        compose.setContent {
            PlannerTheme {
                AccountForm(Screen.LOGIN, UiState(error = 0), {}) { fields, password, _ ->
                    assertEquals("test@example.org", fields.email)
                    assertEquals("test", password)
                    attempts++
                }
            }
        }
        val inputs = compose.onAllNodes(hasSetTextAction())
        inputs[0].performTextInput("test@example.org")
        inputs[1].performTextInput("test")
        compose.onNodeWithText("Повторить").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, attempts) }
    }

    @Test fun failedWeekKeepsCalendarAndRetries() {
        var retries = 0
        compose.setContent {
            PlannerTheme { Schedule(UiState(error = 0), {}, { retries++ }, {}, {}) }
        }
        compose.onNodeWithContentDescription("Следующая неделя").assertExists()
        compose.onNodeWithText("Не удалось подключиться к серверу").assertExists()
        compose.onNodeWithText("Занятий нет").assertDoesNotExist()
        compose.onNodeWithText("Повторить").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test fun offlineNewsKeepsStoriesAndSupportsPullToRefresh() {
        val story = Article("Открытая лекция", "12.12.2026", null, "Анонс", "")
        val state = UiState(news = Snapshot(listOf(story), 1, "offline", 503))
        var retries = 0
        compose.setContent { PlannerTheme { Feed(state, { retries++ }, {}) } }
        compose.onNodeWithText(story.title).assertExists()
        compose.onNodeWithText("Повторить").assertDoesNotExist()
        compose.onRoot().performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test fun unavailableNewsDoesNotLookEmpty() {
        compose.setContent { PlannerTheme { Feed(UiState(newsError = 503), {}, {}) } }
        compose.onNodeWithText("Новости недоступны").assertExists()
        compose.onNodeWithText("Пока нет новостей").assertDoesNotExist()
        compose.onNodeWithText("Повторить").assertHasClickAction()
    }

    @Test fun forbiddenScheduleOffersTeacherGroupSelection() {
        val user = Profile("", "", "", "", "", true)
        var opened = false
        compose.setContent {
            PlannerTheme { Schedule(UiState(user = user, error = 403), {}, {}, { opened = true }, {}) }
        }
        compose.onNodeWithText("Выбрать группу").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(true, opened) }
    }

    @Test fun emptyGroupListOffersScheduleRetry() {
        var retries = 0
        val teacher = Profile("", "", "", "", "", teacher = true)
        compose.setContent {
            PlannerTheme {
                Schedule(UiState(user = teacher, restoring = false), {}, { retries++ }, {}, {})
            }
        }
        compose.onNodeWithText("Доступных групп пока нет").assertExists()
        compose.onNodeWithText("Повторить").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test fun expiredSessionIsNotBadPassword() {
        compose.setContent {
            PlannerTheme {
                AccountForm(Screen.LOGIN, UiState(error = 401, expired = true), {}) { _, _, _ -> }
            }
        }
        compose.onNodeWithText("Сессия истекла").assertExists()
        compose.onNodeWithText("Неверный email или пароль").assertDoesNotExist()
    }

    @Test fun missingDayOffersCurrentWeek() {
        val state = UiState(week = Snapshot(emptyList(), 1, "fresh", coveredDays = emptySet()))
        var selected: LocalDate? = null
        compose.setContent { PlannerTheme { Schedule(state, { selected = it }, {}, {}, {}) } }
        compose.onNodeWithText("Нет данных на эту дату").assertExists()
        compose.onNodeWithText("К текущей неделе").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(state.clock.date, selected) }
    }

    @Test fun untimedLessonStaysVisibleWithoutInventedTimes() {
        val day = LocalDate(2026, 12, 14)
        val lesson = Lesson(day, null, null, "Практика", emptyList(), "", "", null, "")
        val state = UiState(day = day, week = Snapshot(listOf(lesson), 1, "fresh"))
        compose.setContent { PlannerTheme { Schedule(state, {}, {}, {}, {}) } }
        compose.onNodeWithText("Практика").assertExists()
        compose.onNodeWithText("Время не указано").assertExists()
        compose.onNodeWithText("Сейчас").assertDoesNotExist()
    }

    @Test fun savedWeekDoesNotShowConnectionBanner() {
        val clock = LocalDateTime(2026, 12, 14, 9, 20)
        val lesson = Lesson(clock.date, LocalTime(9, 0), LocalTime(10, 30),
            "Практика", listOf(), "", "", null, "")
        val state = UiState(clock = clock, week = Snapshot(listOf(lesson), 1, "offline", 503))
        compose.setContent { PlannerTheme { Schedule(state, {}, {}, {}, {}) } }
        compose.onNodeWithText("Практика").assertExists()
        compose.onNodeWithText("Офлайн-режим").assertDoesNotExist()
        compose.onNodeWithText("Повторить загрузку").assertDoesNotExist()
    }

    @Test fun partialWeekDoesNotPromiseFreeDay() {
        val state = UiState(week = Snapshot(emptyList(), 1, "partial"))
        var retries = 0
        compose.setContent { PlannerTheme { Schedule(state, {}, { retries++ }, {}, {}) } }
        compose.onNodeWithText("Получена только часть расписания").assertExists()
        compose.onNodeWithText("Занятий нет").assertDoesNotExist()
        compose.onNodeWithText("Повторить загрузку").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test fun monthPickerCrossesYearAndReturnsToToday() {
        val clock = LocalDateTime(2026, 12, 31, 12, 0)
        val state = androidx.compose.runtime.mutableStateOf(UiState(clock = clock))
        compose.setContent {
            PlannerTheme {
                Schedule(state.value, { state.value = state.value.copy(day = it) }, {}, {}, {})
            }
        }
        compose.onNodeWithText("Декабрь 2026").performClick()
        compose.onNodeWithContentDescription("Следующий месяц").performClick()
        compose.onNodeWithText("Январь 2027").assertIsDisplayed()
        compose.onNodeWithText("15").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(LocalDate(2027, 1, 15), state.value.day) }
        compose.onNodeWithText("Сегодня").performClick()
        compose.runOnIdle { assertEquals(clock.date, state.value.day) }
    }

    @Test fun advancesOneWeek() {
        val state = UiState()
        var day = state.day
        compose.setContent { PlannerTheme { Schedule(state, { day = it }, {}, {}, {}) } }
        compose.onNodeWithContentDescription("Следующая неделя").performClick()
        compose.runOnIdle { assertEquals(state.day.shift(7), day) }
    }
}
