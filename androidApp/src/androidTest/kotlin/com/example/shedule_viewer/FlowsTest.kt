package com.example.shedule_viewer

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.example.shedule_viewer.presentation.Screen
import com.example.shedule_viewer.presentation.UiState
import com.example.shedule_viewer.ui.screens.AccountForm
import com.example.shedule_viewer.ui.screens.Schedule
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

    @Test fun advancesOneWeek() {
        val state = UiState()
        var day = state.day
        compose.setContent { PlannerTheme { Schedule(state, { day = it }, {}, {}, {}) } }
        compose.onNodeWithContentDescription("Следующая неделя").performClick()
        compose.runOnIdle { assertEquals(state.day.shift(7), day) }
    }
}
