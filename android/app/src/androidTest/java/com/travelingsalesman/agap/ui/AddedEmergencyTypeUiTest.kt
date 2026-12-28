package com.travelingsalesman.agap.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.travelingsalesman.agap.ui.components.EmergencySosJoystick
import com.travelingsalesman.agap.ui.components.EmergencyTypeOption
import com.travelingsalesman.agap.ui.components.defaultEmergencyTypeOptions
import com.travelingsalesman.agap.ui.sos.SosTypePicker
import com.travelingsalesman.agap.ui.theme.AGAPTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** An administrator can add emergency types. The dial and the picker must show their real names. */
class AddedEmergencyTypeUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val sent = mutableListOf<String>()

    @Test
    fun dialShowsTheRealNameAndSendsThatType() {
        showDial("Flood Rescue")
        compose.onNodeWithText("Flood Rescue").assertIsDisplayed()
        compose.onAllNodesWithText("Medical").assertCountEquals(1)

        compose.onNodeWithTag("sos-handle").performTouchInput { swipe(center, center + towardAddedType(), 600) }
        compose.runOnIdle { assertEquals(listOf(ADDED_CODE), sent) }
    }

    @Test
    fun dialDoesNotMoveDuringADragToALongName() {
        showDial(LONG_NAME)
        fun dial() = listOf("Medical", "Disaster", LONG_NAME)
            .map { compose.onNodeWithText(it).getUnclippedBoundsInRoot() }
        val before = dial()

        compose.onNodeWithTag("sos-handle").performTouchInput {
            down(center)
            moveTo(center + towardAddedType(), 500)
        }
        compose.onNodeWithText("Release to send $LONG_NAME SOS").assertIsDisplayed()
        assertEquals(before, dial())

        compose.onNodeWithTag("sos-handle").performTouchInput { cancel() }
        compose.runOnIdle { assertEquals(emptyList<String>(), sent) }
    }

    /** The dial is 280 dp wide on a small phone. */
    @Test
    fun largerTextDoesNotCutOffATwoLineNameOnASmallDial() {
        showDial("Hazardous Materials", fontScale = 1.3f, width = 280.dp)
        assertFalse(textLayout("Hazardous Materials").hasVisualOverflow)
    }

    @Test
    fun longNameGrowsAwayFromTheSosButton() {
        showDial(LONG_NAME, width = 280.dp)
        val label = compose.onNodeWithText(LONG_NAME, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val tapArea = compose.onNodeWithText(LONG_NAME).getUnclippedBoundsInRoot()
        assertTrue("$label beside $tapArea", label.width > tapArea.width && label.right <= tapArea.right + 2.dp)
    }

    @Test
    fun largeTextListShowsTheWholeNameBesideTheCheckMark() {
        showDial(LONG_NAME, fontScale = 2f, width = 320.dp)
        compose.onNodeWithText(LONG_NAME).performScrollTo().performClick().assertIsSelected()
        assertFalse(textLayout(LONG_NAME).hasVisualOverflow)

        val row = compose.onNodeWithText(LONG_NAME).getUnclippedBoundsInRoot()
        val name = compose.onNodeWithText(LONG_NAME, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Room for the check mark: ${row.right - name.right}", row.right - name.right >= 35.dp)
    }

    @Test
    fun pickerShowsTheRealNameAndChoosesThatType() {
        val chosen = mutableListOf<String>()
        compose.setContent {
            AGAPTheme(darkTheme = true) {
                SosTypePicker(typesWith("Flood Rescue"), secondsRemaining = 15, onChosen = { chosen += it.displayName }, onCancel = {})
            }
        }
        compose.onAllNodesWithText("Medical").assertCountEquals(1)
        compose.onNodeWithText("Flood Rescue").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("Flood Rescue"), chosen) }
    }

    private fun showDial(name: String, fontScale: Float = 1f, width: Dp = 360.dp) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            AGAPTheme(darkTheme = false) {
                var selected by remember { mutableStateOf("MEDICAL") }
                Column(Modifier.width(width).verticalScroll(rememberScrollState())) {
                    EmergencySosJoystick(typesWith(name), selected, { selected = it }, { sent += it },
                        isLoading = false, hapticsEnabled = false)
                }
            }
        }
    }

    /** The five standard types come first on the dial, so the added one is at the upper left. */
    private fun typesWith(name: String) = defaultEmergencyTypeOptions() + EmergencyTypeOption(ADDED_CODE, name, "DRRMO")

    private fun Density.towardAddedType() = Offset(-95.dp.toPx(), -55.dp.toPx())

    private fun textLayout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private companion object {
        const val ADDED_CODE = "ADDED"
        const val LONG_NAME = "Violence Against Women and Children"
    }
}
