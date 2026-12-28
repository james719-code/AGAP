package com.travelingsalesman.agap.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.travelingsalesman.agap.core.sos.SosCountdownUiState
import com.travelingsalesman.agap.ui.components.EmergencySosJoystick
import com.travelingsalesman.agap.ui.components.defaultEmergencyTypeOptions
import com.travelingsalesman.agap.ui.sos.SosCountdownContent
import com.travelingsalesman.agap.ui.sos.SosTypePickerContent
import com.travelingsalesman.agap.ui.theme.AGAPTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The SOS controls must fit a small phone, a phone held sideways, and large text. */
class SmallScreenUiTest {
    @get:Rule val compose = createComposeRule()

    private var screen by mutableStateOf(DpSize(360.dp, 640.dp))
    private var fontScale by mutableStateOf(1f)

    @Test fun countdownButtonsAreWholeOnEveryScreen() {
        show {
            SosCountdownContent(
                SosCountdownUiState("ACCIDENT", "Vehicular Collision / Accident", secondsRemaining = 5, progress = 0.1f),
                onCancel = {},
                onSendNow = {}
            )
        }
        onEveryScreen {
            val cancel = assertFits("Cancel", button("Cancel"), minHeight = 64.dp)
            val send = assertFits("Send now", button("Send now"), minHeight = 52.dp)
            assertTrue("Cancel touches Send now on $this", send.top - cancel.bottom >= 8.dp)
            assertFits("The number", compose.onNodeWithContentDescription("Sending in 5 seconds"), minHeight = 24.dp)
        }
    }

    @Test fun pickerShowsEveryTypeAndCancelWhereverItHasTheDial() {
        show { SosTypePickerContent(defaultEmergencyTypeOptions(), secondsRemaining = 15, onChosen = {}, onCancel = {}, onKeepOpen = {}) }
        onEveryScreen(textSizes = listOf(1f)) {
            assertFits("Cancel", button("Cancel"), minHeight = 56.dp)
            listOf("Medical", "Fire", "Accident", "Disaster", "Crime").forEach { assertFits(it, button(it), minHeight = 48.dp) }
        }
    }

    @Test fun compactDialLeavesRoomForTheNavigationBar() {
        show {
            EmergencySosJoystick(
                defaultEmergencyTypeOptions(), "MEDICAL", onTypeSelected = {}, onEmergencyTriggered = {},
                isLoading = false, hapticsEnabled = false, compact = true
            )
        }
        val top = compose.onNodeWithTag(SCREEN).getUnclippedBoundsInRoot().top
        listOf("Disaster", "Accident").forEach {
            // A 640 dp phone has 456 dp between the top bar and the navigation bar, and the status row takes 70.
            val bottom = button(it).getUnclippedBoundsInRoot().bottom - top
            assertTrue("$it ends at $bottom", bottom <= 386.dp)
        }
    }

    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            AGAPTheme(darkTheme = true) { Box(Modifier.requiredSize(screen).testTag(SCREEN)) { content() } }
        }
    }

    private fun onEveryScreen(textSizes: List<Float> = listOf(1f, 1.3f, 2f), check: String.() -> Unit) {
        for (size in listOf(DpSize(360.dp, 640.dp), DpSize(411.dp, 891.dp), DpSize(640.dp, 360.dp), DpSize(891.dp, 411.dp))) {
            for (scale in textSizes) {
                screen = size
                fontScale = scale
                compose.waitForIdle()
                "${size.width} x ${size.height}, text $scale".check()
            }
        }
    }

    private fun String.assertFits(name: String, node: SemanticsNodeInteraction, minHeight: Dp): DpRect {
        val place = node.getUnclippedBoundsInRoot()
        val whole = compose.onNodeWithTag(SCREEN).getUnclippedBoundsInRoot()
        assertTrue("$name is only ${place.height} high on $this", place.height >= minHeight - 0.5.dp)
        assertTrue(
            "$name is off the screen on $this: $place in $whole",
            place.top >= whole.top && place.bottom <= whole.bottom && place.left >= whole.left && place.right <= whole.right
        )
        return place
    }

    private companion object {
        const val SCREEN = "screen"
    }
}
