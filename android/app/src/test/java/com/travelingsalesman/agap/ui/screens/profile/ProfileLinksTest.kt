package com.travelingsalesman.agap.ui.screens.profile

import com.travelingsalesman.agap.ui.navigation.AgapDestinations
import org.junit.Assert.assertEquals
import org.junit.Test

/** These pages have no bottom tab for the role, so the profile page is the way in. */
class ProfileLinksTest {

    private fun routes(role: String?) = profileLinks(role).map { it.route }

    @Test
    fun adminReachesMessagesAndSentAlerts() = assertEquals(
        listOf(
            AgapDestinations.OPERATIONAL_MESSAGES_ROUTE,
            AgapDestinations.SENT_MESSAGES_ROUTE,
            AgapDestinations.CHECK_IN_ROUTE
        ),
        routes("ADMIN")
    )

    @Test
    fun responderReachesCommandMessages() = assertEquals(
        listOf(AgapDestinations.OPERATIONAL_MESSAGES_ROUTE, AgapDestinations.CHECK_IN_ROUTE),
        routes("responder")
    )

    @Test
    fun citizenReachesOwnHistoryButNotOperationalMessages() = assertEquals(
        listOf(AgapDestinations.NOTIFICATIONS_ROUTE, AgapDestinations.CHECK_IN_ROUTE),
        routes(null)
    )
}
