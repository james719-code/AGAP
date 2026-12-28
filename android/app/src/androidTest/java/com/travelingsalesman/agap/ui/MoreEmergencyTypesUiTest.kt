package com.travelingsalesman.agap.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import com.travelingsalesman.agap.ui.components.EmergencySosJoystick
import com.travelingsalesman.agap.ui.components.EmergencyTypeOption
import com.travelingsalesman.agap.ui.components.defaultEmergencyTypeOptions
import com.travelingsalesman.agap.ui.sos.SosTypePicker
import com.travelingsalesman.agap.ui.theme.AGAPTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The SOS dial has six places. With more types than that, More must lead to every one of them. */
class MoreEmergencyTypesUiTest {
    @get:Rule
    val compose = createComposeRule()

    private var types by mutableStateOf(typesWith(added = 2))
    private var isLoading by mutableStateOf(false)
    private val sent = mutableListOf<String>()
    private val chosen = mutableListOf<String>()
    private var cancels = 0
    private var keptOpen = 0

    @Test
    fun sixTypesAllHaveAPlaceAndThereIsNoMore() {
        types = typesWith(added = 1)
        showDial()
        compose.onNodeWithText("More").assertDoesNotExist()
        for (place in 0..UPPER_LEFT) dragTo(place)
        compose.runOnIdle { assertEquals(STANDARD + "ADDED_A", sent) }
    }

    @Test
    fun everyOneOfSevenTypesCanBeSentFromHome() = sendEveryTypeFromHome(added = 2)

    @Test
    fun everyOneOfTwelveTypesCanBeSentFromHome() = sendEveryTypeFromHome(added = 7)

    @Test
    fun everyTypeCanBeSentFromHomeWithLargeText() = sendEveryTypeFromHome(added = 7, fontScale = 2f)

    @Test
    fun draggingToMoreOpensTheListAndSendsNothing() {
        showDial()
        compose.onNodeWithTag(HANDLE).performTouchInput {
            down(center)
            moveTo(center + toward(UPPER_LEFT), 500)
        }
        compose.onNodeWithText("Release to see all types").assertIsDisplayed()
        compose.onNodeWithText(LIST_TITLE).assertDoesNotExist()

        compose.onNodeWithTag(HANDLE).performTouchInput { up() }
        compose.onNodeWithText(LIST_TITLE).assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<String>(), sent) }
    }

    @Test
    fun anEarlyReleaseOrACancelledDragOnMoreDoesNothing() {
        showDial()
        compose.onNodeWithTag(HANDLE).performTouchInput { swipe(center, center + toward(UPPER_LEFT) * 0.4f, 500) }
        compose.onNodeWithTag(HANDLE).performTouchInput {
            down(center)
            moveTo(center + toward(UPPER_LEFT), 500)
            cancel()
        }
        compose.onNodeWithText(LIST_TITLE).assertDoesNotExist()
        compose.runOnIdle { assertEquals(emptyList<String>(), sent) }
    }

    @Test
    fun aTypeAddedDuringADragNeitherMovesTheDialNorPutsMoreUnderTheFinger() {
        types = typesWith(added = 1)
        showDial()
        fun dial() = listOf("Medical", "Disaster", "Added A").map { compose.onNodeWithText(it).getUnclippedBoundsInRoot() }
        val before = dial()
        compose.onNodeWithTag(HANDLE).performTouchInput {
            down(center)
            moveTo(center + toward(UPPER_LEFT), 500)
        }
        compose.runOnIdle { types = typesWith(added = 2) }
        assertEquals(before, dial())

        compose.onNodeWithTag(HANDLE).performTouchInput { up() }
        compose.runOnIdle { assertEquals(listOf("ADDED_A"), sent) }
        compose.onNodeWithText("More").assertIsDisplayed()
    }

    @Test
    fun theDialDoesNotMoveDuringADragToAPickedType() {
        showDial()
        pickOnHome("Added B")
        fun dial() = listOf("Medical", "Disaster", "Added B").map { compose.onNodeWithText(it).getUnclippedBoundsInRoot() }
        val before = dial()
        compose.onNodeWithTag(HANDLE).performTouchInput {
            down(center)
            moveTo(center + toward(UPPER_LEFT), 500)
        }
        compose.onNodeWithText("Release to send Added B SOS").assertExists()
        assertEquals(before, dial())
        compose.onNodeWithTag(HANDLE).performTouchInput { cancel() }
    }

    @Test
    fun moreComesBackWhenThePickedTypeIsRemoved() {
        types = typesWith(added = 3)
        showDial()
        pickOnHome("Added B")
        compose.onNodeWithText("More").assertDoesNotExist()

        compose.runOnIdle { types = types.filter { it.code != "ADDED_B" } }
        compose.onNodeWithText("Added B").assertDoesNotExist()
        compose.onNodeWithText("More").assertIsDisplayed()
    }

    /** The quick settings tile can open the SOS type picker while someone drags on Home. */
    @Test
    fun moreStillOpensAfterADragWasInterrupted() {
        showDial()
        compose.onNodeWithTag(HANDLE).performTouchInput {
            down(center)
            moveTo(center + toward(1), 500)
        }
        compose.runOnIdle { isLoading = true }
        compose.onNodeWithTag(HANDLE).performTouchInput { up() }
        compose.runOnIdle { isLoading = false }
        compose.onNodeWithText("Release to send Fire SOS").assertDoesNotExist()

        compose.onNodeWithText("More").performClick()
        compose.onNodeWithText(LIST_TITLE).assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<String>(), sent) }
    }

    @Test
    fun everyOneOfSevenTypesCanBeChosenInThePicker() = chooseEveryTypeInThePicker(added = 2)

    @Test
    fun everyOneOfTwelveTypesCanBeChosenInThePicker() = chooseEveryTypeInThePicker(added = 7)

    @Test
    fun largeTextListsEveryTypeInThePickerWithoutMore() {
        types = typesWith(added = 7)
        showPicker(fontScale = 2f)
        compose.onNodeWithText("More").assertDoesNotExist()
        types.forEach { compose.onNodeWithText(it.label).performScrollTo().performClick() }
        compose.runOnIdle { assertEquals(types.map { it.code }, chosen) }
    }

    @Test
    fun moreInThePickerChoosesNothingAndBackReturnsToTheDirections() {
        showPicker()
        val directions = "Swipe toward one, or tap it. You can still cancel."
        compose.onNodeWithText("More").performClick()
        compose.onNodeWithText("Added B").assertIsDisplayed()
        compose.onNodeWithText(directions).assertDoesNotExist()

        Espresso.pressBack()
        compose.onNodeWithText(directions).assertIsDisplayed()
        compose.onNodeWithText("Added B").assertDoesNotExist()

        compose.onNodeWithText("What is the emergency?").performTouchInput {
            swipe(center, center + toward(UPPER_LEFT), 200)
        }
        compose.onNodeWithText("Added B").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(emptyList<String>(), chosen)
            assertEquals("Back must not cancel", 0, cancels)
            assertEquals("Each time the list opens", 2, keptOpen)
        }
    }

    @Test
    fun aDoubleTapOnMoreChoosesNothingInThePicker() {
        showPicker()
        compose.onNodeWithText("More").performClick()
        compose.onNodeWithText("Added B").performClick()
        compose.runOnIdle { assertEquals(emptyList<String>(), chosen) }

        waitForTheList()
        compose.onNodeWithText("Added B").performClick()
        compose.runOnIdle { assertEquals(listOf("ADDED_B"), chosen) }
    }

    @Test
    fun scrollingTheListKeepsThePickerOpen() {
        types = typesWith(added = 20)
        showPicker()
        compose.onNodeWithText("More").performClick()
        compose.runOnIdle { keptOpen = 0 }
        compose.onNodeWithText("Cancel").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertTrue("Scrolling shows that someone is choosing", keptOpen > 0) }
    }

    private fun sendEveryTypeFromHome(added: Int, fontScale: Float = 1f) {
        types = typesWith(added)
        showDial(fontScale)
        for (place in 0 until UPPER_LEFT) dragTo(place)
        compose.runOnIdle { assertEquals("The standard types keep their places", STANDARD, sent) }

        types.drop(STANDARD.size).forEachIndexed { index, type ->
            pickOnHome(type.label, opener = if (index == 0) "More" else "All types")
            compose.runOnIdle { assertEquals("Picking a type sends nothing", STANDARD.size + index, sent.size) }
            dragTo(UPPER_LEFT)
        }
        compose.runOnIdle { assertEquals(types.map { it.code }, sent) }
    }

    private fun pickOnHome(name: String, opener: String = "More") {
        compose.onNodeWithText(opener).performScrollTo().performClick()
        compose.onNodeWithText(name).performScrollTo().performClick()
        compose.onNodeWithText(LIST_TITLE).assertDoesNotExist()
        compose.onNodeWithText(name).assertIsSelected()
        compose.onNodeWithText("Drag the red button to $name.").assertExists()
    }

    private fun dragTo(place: Int) {
        // Large text needs scrolling to reach More, which can leave the top of the dial off the screen.
        compose.onNodeWithText("Need help now?").performScrollTo()
        compose.onNodeWithTag(HANDLE).performTouchInput { swipe(center, center + toward(place), 600) }
    }

    private fun chooseEveryTypeInThePicker(added: Int) {
        types = typesWith(added)
        showPicker()
        compose.onNodeWithText("More").performClick()
        waitForTheList()
        types.forEach { compose.onNodeWithText(it.label).performScrollTo().performClick() }
        compose.runOnIdle { assertEquals(types.map { it.code }, chosen) }
    }

    private fun waitForTheList() = compose.mainClock.advanceTimeBy(500)

    private fun showDial(fontScale: Float = 1f) = show(fontScale) {
        var selected by remember { mutableStateOf("MEDICAL") }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            EmergencySosJoystick(types, selected, { selected = it }, { sent += it }, isLoading, hapticsEnabled = false)
        }
    }

    private fun showPicker(fontScale: Float = 1f) = show(fontScale) {
        SosTypePicker(
            emergencyTypes = types,
            secondsRemaining = 15,
            onChosen = { chosen += it.code },
            onCancel = { cancels++ },
            onKeepOpen = { keptOpen++ }
        )
    }

    private fun show(fontScale: Float, content: @Composable () -> Unit) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            AGAPTheme(darkTheme = false, content = content)
        }
    }

    /** The places are 60 degrees apart, clockwise from the top. */
    private fun Density.toward(place: Int): Offset {
        val (x, y) = listOf(0 to -110, 95 to -55, 95 to 55, 0 to 110, -95 to 55, -95 to -55)[place]
        return Offset(x.dp.toPx(), y.dp.toPx())
    }

    private companion object {
        const val HANDLE = "sos-handle"
        const val LIST_TITLE = "All emergency types"
        const val UPPER_LEFT = 5
        val STANDARD = listOf("MEDICAL", "FIRE", "ACCIDENT", "DISASTER", "CRIME")

        fun typesWith(added: Int) = defaultEmergencyTypeOptions().sortedBy { STANDARD.indexOf(it.code) } +
            List(added) { EmergencyTypeOption("ADDED_${'A' + it}", "Added ${'A' + it}", "DRRMO") }
    }
}
