package com.example.shedule_viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.example.shedule_viewer.presentation.Screen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TabTransitionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tabsSlideInBothDirectionsWithoutBlending() {
        lateinit var nav: NavHostController
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Route(Screen.SCHEDULE)) {
                plannerScreens { page ->
                    val color = if (page == Screen.SCHEDULE) Color.Red else Color.Blue
                    Box(Modifier.fillMaxSize().background(color))
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        for (page in listOf(Screen.PROFILE, Screen.SCHEDULE)) {
            compose.runOnIdle {
                nav.navigate(Route(page)) {
                    popUpTo(nav.graph.startDestinationId) { inclusive = true }
                }
            }
            compose.mainClock.advanceTimeBy(128)
            // The first tab stays on the left and the last on the right, with both fully opaque.
            val frame = compose.onRoot().captureToImage().toPixelMap()
            assertEquals(Color.Red, frame[frame.width / 10, frame.height / 2])
            assertEquals(Color.Blue, frame[frame.width * 9 / 10, frame.height / 2])
            compose.mainClock.advanceTimeBy(350)
        }
    }
}
