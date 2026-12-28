package com.travelingsalesman.agap.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.travelingsalesman.agap.ui.components.defaultEmergencyTypeOptions
import com.travelingsalesman.agap.ui.screens.checkin.CheckInContent
import com.travelingsalesman.agap.ui.screens.checkin.CheckInUiState
import com.travelingsalesman.agap.ui.theme.AGAPTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CheckInUiTest {
    @get:Rule val compose = createComposeRule()

    private var types by mutableStateOf(defaultEmergencyTypeOptions())

    @Test fun aTypeRemovedWhileTheFormIsOpenIsNotAskedFor() {
        val armed = mutableListOf<String>()
        compose.setContent {
            AGAPTheme {
                CheckInContent(
                    timer = null,
                    emergencyTypes = types,
                    uiState = CheckInUiState(),
                    onArm = { _, type, _ -> armed += type },
                    onCheckIn = {},
                    onExtend = {},
                    onDismissRaised = {},
                    onAllowExactAlarms = {},
                    onAllowNotifications = {}
                )
            }
        }
        compose.onNodeWithText("30 min").performScrollTo().performClick()
        compose.onNodeWithText("Fire").performScrollTo().performClick().assertIsSelected()

        compose.runOnIdle { types = types.filter { it.code != "FIRE" } }

        compose.onNodeWithText("Fire").assertDoesNotExist()
        compose.onNodeWithText("Medical").assertIsSelected()
        compose.onNodeWithText("Start timer").performClick()
        compose.runOnIdle { assertEquals(listOf("MEDICAL"), armed) }
    }
}
