package com.travelingsalesman.agap.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.travelingsalesman.agap.data.remote.dto.DispatchDto
import com.travelingsalesman.agap.ui.components.AgapBottomBar
import com.travelingsalesman.agap.ui.components.OperationalMetric
import com.travelingsalesman.agap.ui.components.OperationalMetrics
import com.travelingsalesman.agap.ui.navigation.AgapDestinations
import com.travelingsalesman.agap.ui.screens.home.HomeReadiness
import com.travelingsalesman.agap.ui.screens.incidents.DispatchActionCard
import com.travelingsalesman.agap.ui.theme.AGAPTheme
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

/** The words that decide what someone does next must stay whole at every text size Android offers. */
class LargeTextUiTest {
    @get:Rule val compose = createComposeRule()

    private var fontScale by mutableStateOf(1f)

    @Test fun readyPhoneStatusIsNeverCut() {
        show { HomeReadiness(isOnline = true, hasLocationPermission = true, gpsEnabled = true, hasLocationFix = true, meshPeers = 2) }
        assertWhole("Online", "Network", "Ready", "Location", "2 phones", "Relay")
    }

    @Test fun phoneStatusWithProblemsIsNeverCut() {
        show { HomeReadiness(isOnline = false, hasLocationPermission = true, gpsEnabled = false, hasLocationFix = false, meshPeers = 0) }
        assertWhole("Offline", "GPS off", "None")
    }

    @Test fun phoneStatusWhileStillLookingIsNeverCut() {
        show {
            Column {
                HomeReadiness(isOnline = false, hasLocationPermission = true, gpsEnabled = true, hasLocationFix = false, meshPeers = 1)
                HomeReadiness(isOnline = true, hasLocationPermission = false, gpsEnabled = true, hasLocationFix = false, meshPeers = 0)
            }
        }
        assertWhole("Finding…", "1 phone", "Needed")
    }

    @Test fun navigationLabelsAreNeverCut() {
        show { AgapBottomBar(AgapDestinations.INCIDENT_LIST_ROUTE, userRole = "ADMIN", onNavigate = {}, onSosClick = {}) }
        assertWhole("Triage", "Incidents", "SOS", "Manage", "Profile")
    }

    @Test fun counterLabelsAreNeverCut() {
        fun counters(vararg labels: String) = labels.map { OperationalMetric(it, "12", Icons.Outlined.Info, Color.Red) }
        show {
            // As wide as on a 360 dp phone, where the page keeps 16 dp free on both sides.
            Column(Modifier.width(328.dp)) {
                OperationalMetrics(counters("Assigned", "Distance", "ETA"))
                OperationalMetrics(counters("Open", "Dispatched", "Units"))
            }
        }
        assertWhole("Assigned", "Distance", "ETA", "Open", "Dispatched", "Units")
    }

    @Test fun taskButtonsNeverBreakAWord() {
        val task = DispatchDto(id = 1, incidentId = 7, unitId = 3, status = "EN_ROUTE", unitCallsign = "RESCUE 1")
        show {
            Column(Modifier.width(328.dp)) {
                DispatchActionCard(
                    task, listOf("ON_SCENE", "COMPLETED", "CANCELLED"), isUpdating = false,
                    textColor = Color.Black, subTextColor = Color.Black, borderCol = Color.Gray, cardBg = Color.White, onStatusClick = {}
                )
            }
        }
        assertWhole("Mark on scene", "Complete task", "Cancel task")
    }

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            AGAPTheme(darkTheme = false) { content() }
        }
    }

    private fun assertWhole(vararg words: String) {
        for (scale in listOf(1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f)) {
            fontScale = scale
            compose.waitForIdle()
            for (word in words) {
                val layouts = mutableListOf<TextLayoutResult>()
                compose.onNodeWithText(word, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                assertFalse("\"$word\" is cut at text size $scale", layout.multiParagraph.didExceedMaxLines)
                for (line in 0 until layout.lineCount - 1) {
                    assertFalse("\"$word\" breaks inside a word at text size $scale", word[layout.getLineEnd(line) - 1].isLetter())
                }
            }
        }
    }
}
