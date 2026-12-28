package com.travelingsalesman.agap.ui.screens.profile

import com.travelingsalesman.agap.ui.components.BottomBarRise
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.travelingsalesman.agap.ui.components.AgapTopBar
import com.travelingsalesman.agap.ui.components.AgapPageIntro
import com.travelingsalesman.agap.ui.navigation.AgapDestinations
import com.travelingsalesman.agap.ui.theme.AgapButtonColors
import com.travelingsalesman.agap.ui.theme.AgapShape
import com.travelingsalesman.agap.ui.theme.AgapSpacing
import com.travelingsalesman.agap.ui.theme.AgapStatus

internal data class ProfileLink(
    val route: String,
    val icon: ImageVector,
    val title: String,
    val description: String
)

/** Pages with no bottom tab of their own for this role. */
internal fun profileLinks(role: String?): List<ProfileLink> = buildList {
    val messages = AgapDestinations.OPERATIONAL_MESSAGES_ROUTE
    when (role?.uppercase()) {
        "ADMIN" -> {
            add(ProfileLink(messages, Icons.Outlined.Forum, "Messages and broadcasts", "Talk to units or alert everyone"))
            add(ProfileLink(AgapDestinations.SENT_MESSAGES_ROUTE, Icons.Outlined.Outbox, "Sent and relayed alerts", "What this phone sent or passed on"))
        }
        "RESPONDER" ->
            add(ProfileLink(messages, Icons.Outlined.Forum, "Messages with Command", "Updates about your assignments"))
        else ->
            add(ProfileLink(AgapDestinations.NOTIFICATIONS_ROUTE, Icons.Outlined.History, "My SOS and reports", "What you sent, its status, and replies"))
    }
    add(ProfileLink(AgapDestinations.CHECK_IN_ROUTE, Icons.Outlined.Timer, "Check-in timer", "Sends an SOS if you do not check in"))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onNavigateBack: () -> Unit = {},
    onLogout: () -> Unit,
    showBackButton: Boolean = false,
    onNavigateToDetailedProfile: () -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    onNavigateToMessages: (() -> Unit)? = null,
    onOpen: (route: String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    var showCheckInWarning by rememberSaveable { mutableStateOf(false) }
    if (showCheckInWarning) {
        AlertDialog(
            onDismissRequest = { showCheckInWarning = false },
            title = { Text("Your check-in timer is still running") },
            text = { Text(com.travelingsalesman.agap.ui.screens.checkin.SIGN_OUT_WARNING) },
            confirmButton = {
                Button(onClick = { showCheckInWarning = false }) { Text("Stay signed in") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCheckInWarning = false
                    viewModel.logout()
                }, colors = AgapButtonColors.text) { Text("Log out anyway") }
            }
        )
    }
    LaunchedEffect(uiState.isLoggedOut) {
        if (uiState.isLoggedOut) {
            onLogout()
        }
    }

    Scaffold(
        topBar = {
            AgapTopBar(
                title = "PROFILE",
                showBackButton = showBackButton,
                onBackClick = onNavigateBack,
                onNotificationClick = onNavigateToNotifications,
                onMessageClick = onNavigateToMessages
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        val content = @Composable {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = AgapSpacing.lg, vertical = AgapSpacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AgapSpacing.xl)
            ) {
                val isOperator = uiState.role?.uppercase() in setOf("ADMIN", "RESPONDER")
                val links = profileLinks(uiState.role)
                AgapPageIntro(
                    title = if (isOperator) "Your account" else "Your safety profile",
                    description = if (isOperator) "Your details, activity, and settings." else "Keep your details ready for responders.",
                    modifier = Modifier.fillMaxWidth()
                )
                // User Header Card
                UserHeaderCard(
                    name = uiState.userProfile?.fullName?.ifBlank { null } ?: uiState.username ?: "User",
                    role = uiState.role ?: "CITIZEN",
                    onClick = onNavigateToDetailedProfile
                )

                SettingsSection(title = "Your activity") {
                    links.forEach { link ->
                        NavigationRow(link.icon, link.title, link.description, onClick = { onOpen(link.route) })
                    }
                }

                SettingsSection(title = "App") {
                    NavigationRow(
                        icon = Icons.Outlined.Settings,
                        title = "Settings",
                        subtitle = "How alerts are sent, phone access, display, and privacy",
                        onClick = { onOpen(AgapDestinations.SETTINGS_ROUTE) }
                    )
                }

                // Logout Button
                OutlinedButton(
                    onClick = {
                        if (viewModel.isCheckInRunning()) showCheckInWarning = true else viewModel.logout()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                    shape = AgapShape.pill,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AgapStatus.action)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(AgapSpacing.sm))
                    Text("Log out", style = MaterialTheme.typography.labelLarge)
                }

                Spacer(modifier = Modifier.height(BottomBarRise))
            }
        }

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refreshProfile,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserHeaderCard(name: String, role: String, onClick: () -> Unit = {}) {
    val initials = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(2)
        .joinToString("") { it.take(1).uppercase() }
    // Tone-based surface (Material 3) with the brand carried by the avatar, not a black block.
    Surface(
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = AgapShape.xl,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(AgapSpacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(AgapShape.circle)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Text(initials, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimary)
            }

            Spacer(modifier = Modifier.width(AgapSpacing.lg))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(name, style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm), verticalArrangement = Arrangement.spacedBy(AgapSpacing.xs)) {
                    Surface(shape = AgapShape.pill, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
                        Text(
                            role.replace('_', ' ').lowercase().replaceFirstChar { it.titlecase() },
                            modifier = Modifier.padding(horizontal = AgapSpacing.sm, vertical = 3.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text("View details", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically))
                }
            }
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun SettingsSection(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            if (actionLabel != null) {
                Text(
                    text = actionLabel,
                    color = AgapStatus.action,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clickable { onActionClick?.invoke() }
                )
            }
        }
        Spacer(modifier = Modifier.height(AgapSpacing.sm))
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = AgapShape.lg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = AgapSpacing.xs)) {
                content()
            }
        }
    }
}


@Composable
fun PreferenceToggleRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    // The whole row is the switch, so it is easy to hit and a screen reader says what it switches.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 64.dp)
            .padding(horizontal = AgapSpacing.md, vertical = AgapSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIcon(icon, MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(AgapSpacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(modifier = Modifier.width(AgapSpacing.sm))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        )
    }
}

@Composable
fun NavigationRow(icon: ImageVector, title: String, subtitle: String? = null, iconColor: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = AgapSpacing.md, vertical = AgapSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIcon(icon, iconColor)
        Spacer(modifier = Modifier.width(AgapSpacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun TargetRow(
    name: String,
    id: String,
    icon: ImageVector,
    onDelete: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(horizontal = AgapSpacing.md, vertical = AgapSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIcon(icon, AgapStatus.action)
        Spacer(modifier = Modifier.width(AgapSpacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
            Text(id, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Box(
            modifier = Modifier
                .clip(AgapShape.xs)
                .background(AgapStatus.success.copy(alpha = 0.2f))
                .padding(horizontal = AgapSpacing.sm, vertical = AgapSpacing.xs)
        ) {
            Text("Active", color = AgapStatus.success, style = MaterialTheme.typography.labelSmall)
        }
        if (onDelete != null) {
            Spacer(modifier = Modifier.width(AgapSpacing.xs))
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, contentDescription = "Delete Agency", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        } else {
            Spacer(modifier = Modifier.width(AgapSpacing.sm))
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun InfoRow(icon: ImageVector, title: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AgapSpacing.md, vertical = AgapSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIcon(icon, MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(AgapSpacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(AgapSpacing.xs))
            Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun RowIcon(icon: ImageVector, tint: Color) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(AgapShape.md)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
    }
}
