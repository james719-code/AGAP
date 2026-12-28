package com.travelingsalesman.agap.ui.screens.admin

import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.travelingsalesman.agap.data.local.entity.AdminAlertEntity
import com.travelingsalesman.agap.ui.components.ConfirmationDialog
import com.travelingsalesman.agap.ui.components.ConfirmationRequest
import com.travelingsalesman.agap.ui.screens.notifications.NotificationsViewModel
import com.travelingsalesman.agap.ui.theme.*
import com.travelingsalesman.agap.ui.theme.AgapStatus
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BroadcastAlertScreen(
    modifier: Modifier = Modifier,
    viewModel: NotificationsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var isEmergencyMode by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.feedbackMessage) {
        uiState.feedbackMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedback()
        }
    }

    // Auto-scroll to bottom when new alerts arrive
    LaunchedEffect(uiState.adminAlerts.size) {
        if (uiState.adminAlerts.isNotEmpty()) {
            listState.animateScrollToItem(uiState.adminAlerts.size - 1)
        }
    }

    val cardBg = MaterialTheme.colorScheme.surface
    val borderCol = MaterialTheme.colorScheme.surfaceVariant
    val textColor = MaterialTheme.colorScheme.onSurface
    val subTextColor = MaterialTheme.colorScheme.onSurfaceVariant

    // A broadcast reaches everyone at once and can't be taken back, so one wrong tap must not send it.
    var question by remember { mutableStateOf<ConfirmationRequest?>(null) }
    question?.let { asked ->
        ConfirmationDialog(
            request = asked,
            onDismiss = { question = null },
            onConfirm = {
                question = null
                asked.onConfirm()
            }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Chat History Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = AgapSpacing.lg)
            ) {
                if (uiState.adminAlerts.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Outlined.Campaign,
                                contentDescription = null,
                                tint = subTextColor.copy(alpha = 0.5f),
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(Modifier.height(AgapSpacing.sm))
                            Text(
                                text = "No broadcasts sent yet.\nSelect a predefined message below to start.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = subTextColor,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(AgapSpacing.md),
                        contentPadding = PaddingValues(vertical = AgapSpacing.md)
                    ) {
                        // The newest one is at the bottom, as in a chat.
                        items(uiState.adminAlerts.asReversed(), key = { it.id }) { alert ->
                            BroadcastBubble(
                                alert = alert,
                                subTextColor = subTextColor,
                                onStopClick = {
                                    question = ConfirmationRequest(
                                        title = "Stop this broadcast?",
                                        message = "“${alert.body}”\n\nIt ends for everyone, and you can't start it again.",
                                        confirmLabel = "Stop for everyone",
                                        dismissLabel = "Keep it active"
                                    ) { viewModel.stopBroadcast(alert) }
                                }
                            )
                        }
                    }
                }
            }

            // Bottom Selector Area
            Surface(
                color = cardBg,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(width = 1.dp, color = borderCol)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AgapSpacing.md)
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm)
                    ) {
                        Text(
                            text = "PREDEFINED BROADCASTS",
                            modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isEmergencyMode) AgapStatus.action else textColor
                        )

                        Row(
                            modifier = Modifier
                                .toggleable(isEmergencyMode, role = Role.Switch, onValueChange = { isEmergencyMode = it })
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // The label turns into a filled badge, so the row never gets wider.
                            Surface(
                                color = if (isEmergencyMode) RedPrimary else Color.Transparent,
                                contentColor = if (isEmergencyMode) Color.White else textColor,
                                shape = CircleShape
                            ) {
                                Text(
                                    "Emergency Mode",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            Switch(
                                checked = isEmergencyMode,
                                onCheckedChange = null,
                                modifier = Modifier.scale(0.7f),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = RedPrimary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(AgapSpacing.xs))

                    if (uiState.broadcastChoices.isEmpty()) {
                        Text(
                            "Loading message catalog...",
                            style = MaterialTheme.typography.bodySmall,
                            color = subTextColor
                        )
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm),
                            contentPadding = PaddingValues(bottom = AgapSpacing.xs)
                        ) {
                            items(uiState.broadcastChoices, key = { it.id }) { choice ->
                                OutlinedButton(
                                    onClick = {
                                        val asEmergency = isEmergencyMode
                                        question = ConfirmationRequest(
                                            title = if (asEmergency) "Send this emergency alert?" else "Send this broadcast?",
                                            message = "“${choice.messageText}”\n\nIt goes to everyone with the app, over the internet and Bluetooth.",
                                            confirmLabel = "Send to everyone",
                                            destructive = asEmergency,
                                            dismissLabel = "Don't send"
                                        ) { viewModel.broadcastPredefined(choice, asEmergency) }
                                    },
                                    enabled = !uiState.isSending,
                                    modifier = Modifier.widthIn(min = 120.dp, max = 200.dp),
                                    shape = AgapShape.md,
                                    border = if (isEmergencyMode) BorderStroke(1.dp, RedPrimary.copy(alpha = 0.5f)) else BorderStroke(1.dp, borderCol),
                                    contentPadding = PaddingValues(horizontal = AgapSpacing.md, vertical = AgapSpacing.sm),
                                    colors = AgapButtonColors.outlined
                                ) {
                                    Column(horizontalAlignment = Alignment.Start) {
                                        Text(
                                            text = choice.messageText, // never cut: people must see what they send
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isEmergencyMode) AgapStatus.action else textColor
                                        )
                                        Text(
                                            text = "Code ${choice.protocolCode}",
                                            fontSize = 11.sp,
                                            color = subTextColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 100.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BroadcastBubble(
    alert: AdminAlertEntity,
    subTextColor: Color,
    onStopClick: () -> Unit
) {
    val hasEnded = alert.hasEnded()
    val isEmergency = alert.severity == "EMERGENCY" || alert.severity == "CRITICAL"
    val bubbleColor = when {
        hasEnded -> MaterialTheme.colorScheme.surfaceVariant
        isEmergency -> RedPrimary.copy(alpha = 0.1f)
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    }
    val borderColor = when {
        hasEnded -> MaterialTheme.colorScheme.outlineVariant
        isEmergency -> RedPrimary.copy(alpha = 0.3f)
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        // Beside a long name or with large text, the channels move to the next line.
        FlowRow(
            modifier = Modifier.padding(bottom = AgapSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(AgapSpacing.xs, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(AgapSpacing.xs)
        ) {
            Text(
                text = "${alert.authorName ?: "Command"} • ${alert.severity}",
                modifier = Modifier.align(Alignment.CenterVertically),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ChannelBadge(label = "ONLINE", icon = Icons.Outlined.Cloud, color = AgapStatus.success)
            ChannelBadge(label = "BLE MESH", icon = Icons.AutoMirrored.Outlined.BluetoothSearching, color = AgapStatus.info)
        }

        Surface(
            color = bubbleColor,
            shape = AgapShape.md,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(AgapSpacing.md)) {
                if (isEmergency) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Warning, null, tint = AgapStatus.action, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            alert.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Black,
                            color = AgapStatus.action
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    text = alert.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Spacer(Modifier.height(4.dp))
                val timeStr = remember(alert.publishedAt) {
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(alert.publishedAt))
                }
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.End
                )
            }
        }

        if (!hasEnded) {
            TextButton(onClick = onStopClick, colors = AgapButtonColors.text) {
                Text("STOP BROADCAST", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        } else {
            Text(
                text = "ENDED",
                modifier = Modifier.padding(top = AgapSpacing.xs),
                style = MaterialTheme.typography.labelSmall,
                color = subTextColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ChannelBadge(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color) {
    Surface(
        color = color.copy(alpha = 0.15f),
        shape = CircleShape,
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = color, modifier = Modifier.size(12.dp))
            Spacer(modifier = Modifier.width(3.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, softWrap = false)
        }
    }
}
