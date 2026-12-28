package com.travelingsalesman.agap.ui

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import com.travelingsalesman.agap.ui.components.defaultEmergencyTypeOptions
import com.travelingsalesman.agap.ui.sos.SosTypePicker
import com.travelingsalesman.agap.ui.theme.AGAPTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SosTypePickerUiTest {
    @get:Rule
    val compose = createComposeRule()

    private var types by mutableStateOf(defaultEmergencyTypeOptions())
    private val chosen = mutableListOf<String>()
    private var cancels = 0

    @Test
    fun swipesChooseTheJoystickDirectionsAndShortSwipesDoNothing() {
        show(fontScale = 1f)
        saveScreenshot("sos-type-picker")
        swipe(20f, 0f)
        compose.runOnIdle { assertEquals(emptyList<String>(), chosen) }

        swipe(0f, -400f)
        swipe(380f, -120f)
        swipe(240f, 320f)
        swipe(-240f, 320f)
        swipe(-380f, -120f)
        compose.runOnIdle {
            assertEquals(listOf("MEDICAL", "FIRE", "ACCIDENT", "DISASTER", "CRIME"), chosen)
        }
    }

    @Test
    fun removingATypeDuringASwipeDoesNotDropTheChoice() {
        show(fontScale = 1f)
        compose.onNodeWithText("What is the emergency?").performTouchInput {
            down(center)
            moveBy(Offset(380f, -120f))
        }
        compose.runOnIdle { types = types.filter { it.code != "ACCIDENT" } }
        compose.onNodeWithText("What is the emergency?").performTouchInput { up() }

        compose.runOnIdle { assertEquals(listOf("FIRE"), chosen) }
        compose.onNodeWithText("Accident").assertDoesNotExist()
    }

    @Test
    fun tapChoosesAndCancelDoesNot() {
        show(fontScale = 1f)
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle {
            assertEquals(1, cancels)
            assertEquals(emptyList<String>(), chosen)
        }
        compose.onNode(hasText("Fire") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(listOf("FIRE"), chosen) }
    }

    @Test
    fun largeTextKeepsEveryTypeReachable() {
        show(fontScale = 2f)
        saveScreenshot("sos-type-picker-large-text")
        compose.onNodeWithText("Crime").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Cancel").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf("CRIME"), chosen) }
    }

    private fun show(fontScale: Float) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            AGAPTheme(darkTheme = true) {
                SosTypePicker(
                    emergencyTypes = types,
                    secondsRemaining = 15,
                    onChosen = { chosen += it.code },
                    onCancel = { cancels++ }
                )
            }
        }
    }

    private fun swipe(dx: Float, dy: Float) {
        compose.onNodeWithText("What is the emergency?").performTouchInput {
            // The gesture belongs to the whole screen, so it may leave the title.
            swipe(center, center + Offset(dx, dy), durationMillis = 200)
        }
    }

    private fun saveScreenshot(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "ui-review").apply { mkdirs() }
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
