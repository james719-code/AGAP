package com.travelingsalesman.agap.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.travelingsalesman.agap.ui.screens.profile.InfoRow
import com.travelingsalesman.agap.ui.screens.profile.SettingsSection
import com.travelingsalesman.agap.ui.theme.AgapSpacing

@Composable
internal fun AboutLegalPage(page: InfoPage, modifier: Modifier = Modifier) {
    val isTerms = page == InfoPage.TERMS
    val isPrivacy = page == InfoPage.PRIVACY
    val scroll = rememberScrollState()
    val heading = when { isTerms -> "Using AGAP responsibly"; isPrivacy -> "Your information and safety"; else -> "Community-first emergency coordination" }
    val body = when {
        isTerms -> "AGAP supports community emergency communication and response coordination. It does not replace official emergency services. In a life-threatening emergency, contact local emergency services whenever possible.\n\nUse AGAP only for genuine emergencies and operational coordination. You must provide accurate information, avoid impersonation or harmful content, protect other people’s privacy, and follow directions from authorized responders and local authorities. Availability depends on device capability, connectivity, and participating responders; delivery cannot be guaranteed."
        isPrivacy -> "AGAP may process the information you provide for emergency coordination: account details (such as name, username, phone number and email), emergency contacts, optional medical information, incident reports, approximate or precise location when you grant location permission, device and operational identifiers, and responder status.\n\nWe use this information to authenticate accounts, deliver and route emergency alerts, display relevant map and response information, support offline/Bluetooth relay, and maintain safety and service operations. Medical information and precise location are sensitive: provide only what is necessary for emergency response.\n\nInformation is shared only with the AGAP service, authorized administrators/responders involved in coordination, the map services needed to render map tiles, and Google’s Firebase service, which brings the notice of a new task (the unit and the incident number) to a responder’s phone. We do not sell personal information or use it for advertising. You can review or update profile information in the app and can request account or data assistance from the project administrator."
        else -> "AGAP is envisioned as a practical tool for the community: helping people report emergencies, share their location, and connect with responders even when connectivity is limited. It uses cellular delivery with a Bluetooth relay fallback, OpenStreetMap and CARTO map data, Leaflet on the web, and osmdroid on Android."
    }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(scroll).padding(AgapSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AgapSpacing.lg)
    ) {
        Text(heading, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!isTerms && !isPrivacy) {
            SettingsSection(title = "Our vision") {
                InfoRow(Icons.Outlined.Groups, "Built with the community in mind", "We envision AGAP as a practical bridge between citizens, responders, and local emergency coordination—especially when every minute matters.")
            }
            SettingsSection(title = "How AGAP helps") {
                InfoRow(Icons.Outlined.Campaign, "Report and coordinate", "People can send emergency information and location details so the right response team has a clearer picture of what is happening.")
                InfoRow(Icons.Outlined.Route, "Route response information", "Administrators and responders can review incidents, agencies, responder units, and operational status from one system.")
            }
            SettingsSection(title = "Designed for resilience") {
                InfoRow(Icons.Outlined.Bluetooth, "Works beyond one connection", "When conventional connectivity is limited, AGAP can use nearby Bluetooth relay capabilities to help carry emergency messages between participating devices.")
                InfoRow(Icons.Outlined.LocationOn, "Location when it matters", "Location is used only to support emergency reporting, response awareness, and map-based coordination when permission is granted.")
            }
            SettingsSection(title = "Community responsibility") {
                InfoRow(Icons.Outlined.VolunteerActivism, "Use it responsibly", "AGAP is a support tool for real incidents and coordination. It complements—but never replaces—official emergency services and local authority guidance.")
            }
            SettingsSection(title = "Developers") {
                InfoRow(Icons.Outlined.Person, "James Ryan Sentelices Gallego", "Team Leader — Software Development, AI/ML, UI/UX, Disaster Risk Reduction, Education, and Community Development.")
                InfoRow(Icons.Outlined.Person, "Diomar Balasta Molina", "Team Member — Software Development and Research.")
                InfoRow(Icons.Outlined.Person, "Jay Virgil Alto Romero", "Team Member — Software Development, UI/UX, and Creative Industries.")
                InfoRow(Icons.Outlined.Person, "Gil IV Miguel Salvador I. Cea", "Team Member — Software Development, AI/ML, Data Analytics, Community Development, and UI/UX.")
            }
        }
        SettingsSection(title = when { isPrivacy -> "Your controls"; isTerms -> "Map attribution"; else -> "Technology used" }) {
            InfoRow(Icons.Outlined.Map, "OpenStreetMap & CARTO", "Map data and tile attribution.")
            InfoRow(Icons.Outlined.Cloud, "Offline-ready delivery", "Cellular synchronization and Bluetooth relay fallback.")
            InfoRow(Icons.Outlined.PhoneAndroid, "Android & web maps", "osmdroid for Android and Leaflet for the web command center.")
        }
    }
}
