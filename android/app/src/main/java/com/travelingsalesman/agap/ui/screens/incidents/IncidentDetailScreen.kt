package com.travelingsalesman.agap.ui.screens.incidents

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.travelingsalesman.agap.data.local.entity.IncidentMessageEntity
import com.travelingsalesman.agap.data.local.entity.PredefinedMessageEntity
import com.travelingsalesman.agap.data.local.TransmissionMode
import com.travelingsalesman.agap.data.remote.dto.DispatchDto
import com.travelingsalesman.agap.domain.model.ResponseSteps
import com.travelingsalesman.agap.ui.components.coordinateText
import com.travelingsalesman.agap.ui.components.AgapTopBar
import com.travelingsalesman.agap.ui.components.ConfirmationDialog
import com.travelingsalesman.agap.ui.components.ConfirmationRequest
import com.travelingsalesman.agap.ui.components.StatusBadge
import com.travelingsalesman.agap.ui.components.incidentChannelLabel
import com.travelingsalesman.agap.ui.components.incidentClosingQuestion
import com.travelingsalesman.agap.ui.components.readableCode
import com.travelingsalesman.agap.ui.components.taskClosingQuestion
import com.travelingsalesman.agap.ui.components.taskStepLabel
import com.travelingsalesman.agap.ui.map.OsmdroidMapView
import com.travelingsalesman.agap.ui.theme.*
import com.travelingsalesman.agap.ui.theme.AgapStatus
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun IncidentDetailScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: IncidentDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        viewModel.startAutoSync()
        onDispose { viewModel.stopAutoSync() }
    }
    val incident = uiState.incident
    var selectedTab by remember { mutableIntStateOf(0) }
    var showAssignDialog by remember { mutableStateOf(false) }
    val canUseMessages = uiState.canAccessMessages

    LaunchedEffect(canUseMessages) {
        if (!canUseMessages && selectedTab == 1) selectedTab = 0
    }

    val bgColor = MaterialTheme.colorScheme.background
    val cardBg = MaterialTheme.colorScheme.surface
    val borderCol = MaterialTheme.colorScheme.surfaceVariant
    val textColor = MaterialTheme.colorScheme.onSurface
    val subTextColor = MaterialTheme.colorScheme.onSurfaceVariant

    Scaffold(
        topBar = {
            AgapTopBar(
                title = "INCIDENT DETAILS",
                showBackButton = true,
                onBackClick = onNavigateBack
            )
        },
        containerColor = bgColor
    ) { innerPadding ->
        if (incident == null) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = AgapStatus.action)
            }
        } else {
            val emergencyType = EmergencyType.fromCode(incident.emergencyType)
            val hasIncidentCoordinates =
                incident.latitude in -90.0..90.0 &&
                    incident.longitude in -180.0..180.0 &&
                    !(incident.latitude == 0.0 && incident.longitude == 0.0)

            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                TabRow(
                    selectedTabIndex = if (canUseMessages) selectedTab else 0,
                    containerColor = cardBg,
                    contentColor = AgapStatus.action,
                    divider = { HorizontalDivider(color = borderCol.copy(alpha = 0.5f)) }
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("DETAILS", fontWeight = FontWeight.Bold) }
                    )
                    if (canUseMessages) {
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("MESSAGES", fontWeight = FontWeight.Bold) }
                        )
                    }
                }

                if (selectedTab == 0 || !canUseMessages) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(AgapSpacing.lg)
                    ) {
                        // Map preview card
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(AgapShape.lg)
                                .border(width = 1.dp, color = borderCol, shape = AgapShape.lg),
                            colors = CardDefaults.cardColors(containerColor = cardBg)
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (hasIncidentCoordinates) {
                                    // Passing targetIncident is deliberate: OsmdroidMapView
                                    // both creates the focused incident marker and moves the
                                    // camera to these exact stored coordinates.
                                    OsmdroidMapView(
                                        modifier = Modifier.fillMaxSize(),
                                        incidents = listOf(incident),
                                        targetIncident = incident,
                                        isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f,
                                        zoomLevel = 17.0
                                    )
                                    Surface(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(AgapSpacing.sm),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                        shape = AgapShape.sm,
                                        tonalElevation = 4.dp
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(
                                                horizontal = AgapSpacing.sm,
                                                vertical = AgapSpacing.sm
                                            ),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Outlined.LocationOn,
                                                contentDescription = null,
                                                tint = AgapStatus.action,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(AgapSpacing.xs))
                                            Text(
                                                text = "%.6f, %.6f".format(incident.latitude, incident.longitude),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(AgapSpacing.xxl),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            Icons.Outlined.LocationOff,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Spacer(Modifier.height(AgapSpacing.sm))
                                        Text(
                                            "Incident coordinates unavailable",
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            "The map will pin this incident as soon as valid GPS coordinates are stored.",
                                            style = MaterialTheme.typography.bodySmall,
                                            textAlign = TextAlign.Center,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(AgapSpacing.lg))

                        // Detail Card
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AgapShape.lg)
                                .border(width = 1.dp, color = borderCol, shape = AgapShape.lg),
                            shape = AgapShape.lg,
                            colors = CardDefaults.cardColors(containerColor = cardBg)
                        ) {
                            Column(modifier = Modifier.padding(AgapSpacing.lg)) {
                                // Beside large text, the status moves to its own line instead of breaking a word.
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(AgapSpacing.xs)
                                ) {
                                    Text(
                                        text = emergencyType.label.uppercase(),
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Black,
                                        color = textColorForAccent(emergencyType.color),
                                        letterSpacing = 0.5.sp
                                    )
                                    StatusBadge(incident.status, Modifier.align(Alignment.CenterVertically))
                                }

                                Spacer(modifier = Modifier.height(AgapSpacing.md))

                                DetailRow("Incident ID", incident.incidentId, textColor, subTextColor)
                                HorizontalDivider(modifier = Modifier.padding(vertical = AgapSpacing.xs), color = borderCol.copy(alpha = 0.5f))
                                DetailRow("Channel", incidentChannelLabel(incident), textColor, subTextColor)
                                HorizontalDivider(modifier = Modifier.padding(vertical = AgapSpacing.xs), color = borderCol.copy(alpha = 0.5f))
                                DetailRow("Target Agency", targetAgencyTypeForIncident(incident), textColor, subTextColor)
                                HorizontalDivider(modifier = Modifier.padding(vertical = AgapSpacing.xs), color = borderCol.copy(alpha = 0.5f))
                                DetailRow("Coordinates", coordinateText(incident.latitude, incident.longitude, decimals = 6), textColor, subTextColor)
                                HorizontalDivider(modifier = Modifier.padding(vertical = AgapSpacing.xs), color = borderCol.copy(alpha = 0.5f))
                                DetailRow("Altitude", if (incident.altitude != 0.0) "%.0f m".format(incident.altitude) else "Not reported", textColor, subTextColor)
                                HorizontalDivider(modifier = Modifier.padding(vertical = AgapSpacing.xs), color = borderCol.copy(alpha = 0.5f))
                                DetailRow("GPS Accuracy", if (incident.gpsAccuracy > 0.0) "Within %.0f m".format(incident.gpsAccuracy) else "Not reported", textColor, subTextColor)
                                HorizontalDivider(modifier = Modifier.padding(vertical = AgapSpacing.xs), color = borderCol.copy(alpha = 0.5f))
                                val timeFormat = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()) }
                                DetailRow("Time", timeFormat.format(Date(incident.timestamp)), textColor, subTextColor)
                            }
                        }

                        // Responder actions
                        if (uiState.userRole.uppercase() == "RESPONDER" || uiState.userRole.uppercase() == "ADMIN") {
                            Spacer(modifier = Modifier.height(AgapSpacing.xl))

                            val isClosed = ResponseSteps.isIncidentClosed(incident.status)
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

                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = AgapSpacing.xs, vertical = AgapSpacing.xs),
                                horizontalArrangement = Arrangement.spacedBy(AgapSpacing.md)
                            ) {
                                Text(
                                    text = "OPERATIONAL DISPATCH & ACTIONS",
                                    modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    color = subTextColor,
                                    letterSpacing = 1.sp
                                )

                                if (uiState.userRole.uppercase() == "ADMIN" && !isClosed) {
                                    Button(
                                        onClick = {
                                            viewModel.fetchAvailableResponders()
                                            showAssignDialog = true
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = RedPrimary),
                                        shape = AgapShape.sm,
                                        contentPadding = PaddingValues(
                                            horizontal = AgapSpacing.md,
                                            vertical = AgapSpacing.xs
                                        )
                                    ) {
                                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(AgapSpacing.xs))
                                        Text("ASSIGN UNIT", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(AgapSpacing.sm))

                            // Only command can change the status of the whole incident.
                            if (uiState.userRole.uppercase() == "ADMIN") Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(AgapShape.md)
                                    .border(width = 1.dp, color = borderCol, shape = AgapShape.md),
                                colors = CardDefaults.cardColors(containerColor = cardBg)
                            ) {
                                Column(modifier = Modifier.padding(AgapSpacing.md)) {
                                    Text(
                                        text = "Update incident status",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = subTextColor
                                    )
                                    Spacer(modifier = Modifier.height(AgapSpacing.sm))
                                    if (isClosed) {
                                        Text(
                                            text = "This incident is closed. Its status can't change any more.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = textColor
                                        )
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm)
                                    ) {
                                        ResponseSteps.afterIncident(incident.status).forEach { st ->
                                            val col = when (st) {
                                                "ACKNOWLEDGED" -> AgapStatus.info
                                                "DISPATCHED", "EN_ROUTE" -> AgapStatus.warning
                                                "ON_SCENE" -> AgapStatus.action
                                                "RESOLVED" -> AgapStatus.success
                                                else -> subTextColor
                                            }
                                            val update = { viewModel.updateStatus(st) }
                                            OutlinedButton(
                                                onClick = {
                                                    val asked = incidentClosingQuestion(st, "${emergencyType.label} #${incident.incidentId}", update)
                                                    if (asked == null) update() else question = asked
                                                },
                                                enabled = !uiState.isUpdatingStatus,
                                                shape = AgapShape.sm,
                                                border = BorderStroke(1.dp, col),
                                                colors = AgapButtonColors.outlined
                                            ) {
                                                Text(readableCode(st), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = col)
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(AgapSpacing.md))

                            if (uiState.isLoadingDispatches) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AgapStatus.action)
                            } else if (uiState.dispatches.isEmpty()) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = cardBg,
                                    shape = AgapShape.md,
                                    border = BorderStroke(1.dp, borderCol)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(AgapSpacing.lg),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            "No assigned responder units yet.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = subTextColor
                                        )
                                        if (uiState.userRole.uppercase() == "ADMIN" && !isClosed) {
                                            Spacer(Modifier.height(AgapSpacing.sm))
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.fetchAvailableResponders()
                                                    showAssignDialog = true
                                                },
                                                shape = AgapShape.sm,
                                                colors = AgapButtonColors.outlined
                                            ) {
                                                Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(AgapSpacing.sm))
                                                Text("Assign Available Field Unit", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            } else {
                                uiState.dispatches.forEach { dispatch ->
                                    DispatchActionCard(
                                        dispatch = dispatch,
                                        // A responder can only change the task of their own unit.
                                        steps = if (uiState.userRole.uppercase() == "ADMIN" || dispatch.id in uiState.responderDispatchIds) {
                                            ResponseSteps.afterDispatch(dispatch.status)
                                        } else emptyList(),
                                        isUpdating = uiState.isUpdatingStatus,
                                        textColor = textColor,
                                        subTextColor = subTextColor,
                                        borderCol = borderCol,
                                        cardBg = cardBg,
                                        onStatusClick = { status ->
                                            val update = { viewModel.updateDispatchStatus(dispatch.id, status) }
                                            val unit = dispatch.unitCallsign ?: "Unit #${dispatch.unitId}"
                                            val asked = taskClosingQuestion(status, unit, dispatch.incidentId, update)
                                            if (asked == null) update() else question = asked
                                        }
                                    )
                                    Spacer(modifier = Modifier.height(AgapSpacing.sm))
                                }
                            }
                        }
                    }
                } else if (canUseMessages) {
                    // Communications / Messaging Tab. Access is already
                    // assignment-gated by the ViewModel, including cached Room data.
                    CommunicationsTab(
                        messages = uiState.messages,
                        replyChoices = uiState.replyChoices,
                        userCanReply = true,
                        transmissionMode = uiState.transmissionMode,
                        isSending = uiState.isSendingMessage,
                        onSendReply = viewModel::sendReply,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Assign Unit Selection Dialog
            if (showAssignDialog) {
                AlertDialog(
                    onDismissRequest = { showAssignDialog = false },
                    title = {
                        Text(
                            text = "Assign responder unit",
                            fontWeight = FontWeight.Black,
                            fontSize = 16.sp
                        )
                    },
                    text = {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Select an available field unit to dispatch to Incident #${incident.incidentId}:",
                                style = MaterialTheme.typography.bodySmall,
                                color = subTextColor
                            )
                            Spacer(Modifier.height(AgapSpacing.md))
                            if (uiState.availableResponders.isEmpty()) {
                                Text(
                                    text = "No available IDLE units found.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AgapStatus.warning
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 280.dp),
                                    verticalArrangement = Arrangement.spacedBy(AgapSpacing.sm)
                                ) {
                                    items(uiState.availableResponders) { unit ->
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                            shape = AgapShape.sm
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(AgapSpacing.sm),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = unit.unitCallsign.ifBlank { "Unit #${unit.id}" },
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp
                                                    )
                                                    Text(
                                                        text = "Agency #${unit.agencyId} • ${unit.status.uppercase()}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = subTextColor
                                                    )
                                                }
                                                Button(
                                                    onClick = {
                                                        viewModel.dispatchUnit(unit.id)
                                                        showAssignDialog = false
                                                    },
                                                    enabled = !uiState.isDispatchingUnit,
                                                    colors = ButtonDefaults.buttonColors(containerColor = RedPrimary),
                                                    shape = AgapShape.xs,
                                                    contentPadding = PaddingValues(
                                                        horizontal = AgapSpacing.sm,
                                                        vertical = AgapSpacing.xs
                                                    )
                                                ) {
                                                    Text("DISPATCH", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { showAssignDialog = false }) {
                            Text("CLOSE", color = textColor)
                        }
                    }
                )
            }
        }

        uiState.feedbackMessage?.let { msg ->
            Snackbar(
                action = {
                    TextButton(onClick = viewModel::clearFeedbackMessage) {
                        Text("DISMISS", color = Color.White)
                    }
                },
                containerColor = SlateSurface,
                contentColor = SlateTextPrimary
            ) {
                Text(msg)
            }
        }
    }
}

@Composable
private fun CommunicationsTab(
    messages: List<IncidentMessageEntity>,
    replyChoices: List<PredefinedMessageEntity>,
    userCanReply: Boolean,
    transmissionMode: TransmissionMode,
    isSending: Boolean,
    onSendReply: (PredefinedMessageEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(AgapSpacing.xxl),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (userCanReply) "No messages yet. Pick a reply below to send the first one." else "No messages yet.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = AgapSpacing.lg),
                contentPadding = PaddingValues(vertical = AgapSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(AgapSpacing.md),
                reverseLayout = true
            ) {
                items(messages.reversed(), key = { it.id }) { message ->
                    MessageBubble(message)
                }
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AgapSpacing.md, vertical = AgapSpacing.md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Operational replies",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = when (transmissionMode) {
                                TransmissionMode.FORCE_BLE_MESH -> "Cached server catalog • Nearby/BLE relay only"
                                TransmissionMode.FORCE_INTERNET -> "Cached server catalog • Internet direct"
                                TransmissionMode.AUTO -> "Cached server catalog • Internet first, nearby relay fallback"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = AgapStatus.action
                        )
                    }
                }

                Spacer(Modifier.height(AgapSpacing.sm))

                if (!userCanReply) {
                    Text(
                        text = "Operational replies from responders and command appear here automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (replyChoices.isEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = AgapShape.md
                    ) {
                        Row(
                            modifier = Modifier.padding(AgapSpacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(AgapSpacing.sm))
                            Text(
                                "No cached reply catalog yet. Connect to the server once to download the fixed choices.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm),
                        contentPadding = PaddingValues(end = AgapSpacing.sm)
                    ) {
                        items(replyChoices, key = { it.id }) { choice ->
                            OutlinedButton(
                                onClick = { onSendReply(choice) },
                                enabled = !isSending,
                                modifier = Modifier.widthIn(min = 150.dp, max = 230.dp),
                                shape = AgapShape.md,
                                contentPadding = PaddingValues(
                                    horizontal = AgapSpacing.md,
                                    vertical = AgapSpacing.sm
                                ),
                                colors = AgapButtonColors.outlined
                            ) {
                                Column(horizontalAlignment = Alignment.Start) {
                                    Text(
                                        choice.messageText, // never cut: one tap sends it
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "${choice.messageType} • Code ${choice.protocolCode}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageBubble(message: IncidentMessageEntity) {
    val isSystem = message.isSystem
    val isOwn = message.senderName.equals("You", ignoreCase = true)
    val alignment = when {
        isSystem -> Alignment.CenterHorizontally
        isOwn -> Alignment.End
        else -> Alignment.Start
    }
    val bubbleColor = when {
        isSystem -> Color.Transparent
        isOwn -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val textColor = if (isSystem) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface

    val isMesh = message.channel.contains("MESH", ignoreCase = true) ||
        message.channel.contains("BLE", ignoreCase = true)

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = alignment) {
        if (!isSystem) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(start = AgapSpacing.sm, end = AgapSpacing.sm, bottom = AgapSpacing.xs)
            ) {
                Text(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    text = buildString {
                        append(message.senderName)
                        append(" • ")
                        append(message.senderRole)
                        if (message.predefinedCode != null) {
                            append(" • Code ")
                            append(message.predefinedCode)
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Transport origin badge: BLE MESH vs ONLINE
                Surface(
                    color = if (isMesh) AgapStatus.info.copy(alpha = 0.25f) else GreenOnline.copy(alpha = 0.2f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, if (isMesh) AgapStatus.info else GreenOnline.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isMesh) Icons.AutoMirrored.Outlined.BluetoothSearching else Icons.Outlined.Cloud,
                            contentDescription = if (isMesh) "BLE Mesh" else "Online",
                            tint = if (isMesh) AgapStatus.info else AgapStatus.success,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (isMesh) "BLE MESH" else "ONLINE",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isMesh) AgapStatus.info else AgapStatus.success
                        )
                    }
                }
            }
        }
        
        Surface(
            color = bubbleColor,
            shape = if (isSystem) RectangleShape else AgapShape.md,
            modifier = Modifier.widthIn(max = 280.dp)
        ) {
            Text(
                text = message.messageContent,
                modifier = Modifier.padding(if (isSystem) AgapSpacing.xs else AgapSpacing.md),
                style = if (isSystem) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                color = textColor,
                textAlign = if (isSystem) TextAlign.Center else TextAlign.Start,
                fontWeight = if (isSystem) FontWeight.Bold else FontWeight.Normal
            )
        }
        if (!isSystem && message.deliveryState !in setOf("RECEIVED", "DELIVERED")) {
            Text(
                text = when (message.deliveryState) {
                    "RELAY_QUEUED" -> "Queued for nearby relay"
                    "QUEUED_FOR_INTERNET" -> "Queued for Internet"
                    "SYNC_FAILED" -> "Waiting for manual retry"
                    "SENDING" -> "Sending…"
                    else -> message.deliveryState.replace('_', ' ').lowercase()
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = AgapSpacing.sm, top = AgapSpacing.xs)
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, textColor: Color, subTextColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AgapSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(AgapSpacing.md)
    ) {
        Text(text = label, color = subTextColor, fontSize = 12.sp)
        Text(
            text = value,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun targetAgencyTypeForIncident(incident: com.travelingsalesman.agap.data.local.entity.IncidentEntity): String {
    incident.description
        ?.substringAfter("Target agency: ", missingDelimiterValue = "")
        ?.takeIf { it.isNotBlank() }
        ?.let { return it }

    return when (incident.emergencyType.uppercase()) {
        "MEDICAL" -> "MEDICAL"
        "FIRE" -> "FIRE"
        "CRIME" -> "POLICE"
        "ACCIDENT" -> "RESCUE"
        "DISASTER" -> "DRRMO"
        else -> "UNASSIGNED"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DispatchActionCard(
    dispatch: DispatchDto,
    steps: List<String>,
    isUpdating: Boolean,
    textColor: Color,
    subTextColor: Color,
    borderCol: Color,
    cardBg: Color,
    onStatusClick: (String) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(width = 1.dp, color = borderCol, shape = AgapShape.md),
        shape = AgapShape.md,
        colors = CardDefaults.cardColors(containerColor = cardBg)
    ) {
        Column(modifier = Modifier.padding(AgapSpacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dispatch.unitCallsign ?: "Unit #${dispatch.unitId}",
                        color = textColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = listOfNotNull(dispatch.agencyName, dispatch.responderName).joinToString(" / ").ifBlank { "Responder assignment" },
                        color = subTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                StatusBadge(status = dispatch.status)
            }

            if (steps.isNotEmpty()) {
                Spacer(modifier = Modifier.height(AgapSpacing.md))
                Button(
                    onClick = { onStatusClick(steps.first()) },
                    enabled = !isUpdating,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = AgapShape.md
                ) {
                    Text(taskStepLabel(steps.first()), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                }
                // On a line of their own, so nobody cancels a task by missing the button above.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm)) {
                    steps.drop(1).forEach { step ->
                        OutlinedButton(
                            onClick = { onStatusClick(step) },
                            enabled = !isUpdating,
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = AgapShape.md,
                            colors = AgapButtonColors.outlined
                        ) {
                            Text(taskStepLabel(step), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
