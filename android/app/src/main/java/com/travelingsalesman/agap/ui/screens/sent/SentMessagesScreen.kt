package com.travelingsalesman.agap.ui.screens.sent

import com.travelingsalesman.agap.ui.components.BottomBarRise
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.travelingsalesman.agap.core.bluetooth.BleMeshPacketCodec
import com.travelingsalesman.agap.data.local.entity.AdminAlertEntity
import com.travelingsalesman.agap.data.local.entity.NotificationEntity
import com.travelingsalesman.agap.data.local.entity.PendingPacketEntity
import com.travelingsalesman.agap.data.local.entity.RelayQueueEntity
import com.travelingsalesman.agap.ui.components.coordinateText
import com.travelingsalesman.agap.ui.components.*
import com.travelingsalesman.agap.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SentTab(val title: String) {
    MY_SOS("MY SOS"),
    QUEUE("QUEUE"),
    RELAYED("RELAYED")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SentMessagesScreen(
    modifier: Modifier = Modifier,
    onNavigateBack: () -> Unit = {},
    onNavigateToDetail: (String) -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    onNavigateToMessages: (() -> Unit)? = null,
    showBackButton: Boolean = false,
    viewModel: SentMessagesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val emergencyTypes by viewModel.emergencyTypes.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableStateOf(SentTab.MY_SOS) }
    
    var selectedAnnouncement by remember { mutableStateOf<NotificationEntity?>(null) }
    var selectedAlert by remember { mutableStateOf<AdminAlertEntity?>(null) }

    DisposableEffect(Unit) {
        viewModel.startAutoSync()
        onDispose { viewModel.stopAutoSync() }
    }

    LaunchedEffect(uiState.feedbackMessage) {
        uiState.feedbackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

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

    val bgColor = MaterialTheme.colorScheme.background
    val cardBg = MaterialTheme.colorScheme.surface
    val borderCol = MaterialTheme.colorScheme.surfaceVariant
    val textColor = MaterialTheme.colorScheme.onSurface
    val subTextColor = MaterialTheme.colorScheme.onSurfaceVariant

    val isCitizen = uiState.userRole.uppercase() == "CITIZEN"

    Scaffold(
        topBar = {
            AgapTopBar(
                title = if (isCitizen) "Alerts" else "Sent and relayed alerts",
                showBackButton = showBackButton,
                onBackClick = onNavigateBack,
                onNotificationClick = onNavigateToNotifications,
                onMessageClick = onNavigateToMessages,
                notificationCount = uiState.unreadNotificationCount,
                pendingPacketCount = uiState.pendingDeliveryCount
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.padding(bottom = BottomBarRise)) },
        containerColor = bgColor
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(horizontal = AgapSpacing.lg)
            ) {
                if (isCitizen) {
                    Spacer(modifier = Modifier.height(AgapSpacing.md))
                    AgapPageIntro(
                        title = "Community updates",
                        description = "Official advisories to keep you informed and prepared.",
                        modifier = Modifier.padding(bottom = AgapSpacing.md)
                    )
                    OutlinedButton(
                        onClick = onNavigateToNotifications,
                        modifier = Modifier.fillMaxWidth().padding(bottom = AgapSpacing.md),
                        colors = AgapButtonColors.outlined
                    ) { Text("See my SOS and reports") }
                }

                // Header Metrics Card (Hidden for Citizens as they only see Announcements)
                if (!isCitizen) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = AgapSpacing.md)
                            .clip(AgapShape.lg)
                            .border(width = 1.dp, color = borderCol, shape = AgapShape.lg),
                        colors = CardDefaults.cardColors(containerColor = cardBg)
                    ) {
                        Column(modifier = Modifier.padding(AgapSpacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.Send,
                                        contentDescription = null,
                                        tint = AgapStatus.action,
                                        modifier = Modifier.padding(end = AgapSpacing.xs)
                                    )
                                    Text(
                                        text = "Delivery summary",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = textColor
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(AgapSpacing.md))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                MetricItem("My SOS", "${uiState.mySosHistory.size}", AgapStatus.action, subTextColor)
                                MetricItem("Queue", "${uiState.meshQueue.size + uiState.waitingUploads.size}", AgapStatus.warning, subTextColor)
                                MetricItem("Relayed", "${uiState.relayedEvents.size}", AgapStatus.success, subTextColor)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(AgapSpacing.md))
                }

                if (!isCitizen) {
                    // Primary Tab Row for Responders & Admins
                    PrimaryTabRow(
                        selectedTabIndex = selectedTab.ordinal,
                        containerColor = bgColor,
                        contentColor = AgapStatus.action,
                        indicator = {
                            TabRowDefaults.PrimaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(selectedTab.ordinal),
                                color = AgapStatus.action
                            )
                        },
                        divider = { HorizontalDivider(color = borderCol.copy(alpha = 0.5f)) }
                    ) {
                        SentTab.entries.forEach { tab ->
                            val isSelected = selectedTab == tab
                            Tab(
                                selected = isSelected,
                                onClick = { selectedTab = tab },
                                text = {
                                    LimitTextSize(1.3f) {
                                        Text(
                                            text = tab.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) AgapStatus.action else subTextColor
                                        )
                                    }
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(AgapSpacing.md))
                }

                // Tab Content
                when {
                    isCitizen -> {
                        val unifiedFeed = remember(uiState.announcements, uiState.adminAlerts) {
                            (uiState.announcements.map { it.createdAt to it } + 
                             uiState.adminAlerts.map { it.publishedAt to it })
                                .sortedByDescending { it.first }
                                .map { it.second }
                        }

                        if (unifiedFeed.isEmpty()) {
                            EmptyStatePlaceholder(
                                message = "No admin announcements yet.",
                                subMessage = "When the Central Command Center sends an official broadcast, it will appear here.",
                                textColor = textColor,
                                subTextColor = subTextColor
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(AgapSpacing.sm),
                                contentPadding = PaddingValues(bottom = AgapSpacing.xxl + BottomBarRise)
                            ) {
                                item {
                                    LatestAnnouncementsHeader(
                                        count = unifiedFeed.size,
                                        textColor = textColor
                                    )
                                }

                                items(unifiedFeed, key = { item ->
                                    when (item) {
                                        is NotificationEntity -> "ann_${item.id}"
                                        is AdminAlertEntity -> "adm_${item.id}"
                                        else -> "unk_${item.hashCode()}"
                                    }
                                }) { item ->
                                    when (item) {
                                        is NotificationEntity -> {
                                            AnnouncementCard(
                                                announcement = item,
                                                textColor = textColor,
                                                subTextColor = subTextColor,
                                                onClick = {
                                                    selectedAnnouncement = item
                                                    viewModel.markAsRead(item.id)
                                                }
                                            )
                                        }
                                        is AdminAlertEntity -> {
                                            AdminAlertCard(
                                                alert = item,
                                                textColor = textColor,
                                                subTextColor = subTextColor,
                                                onClick = { 
                                                    selectedAlert = item
                                                    viewModel.markAlertAsRead(item.id) 
                                                }
                                            )
                                        }
                                    }
                                }

                                item {
                                    Spacer(modifier = Modifier.height(AgapSpacing.sm))
                                    AdminInfoBox(
                                        subTextColor = subTextColor
                                    )
                                }
                            }
                        }
                    }
                    selectedTab == SentTab.MY_SOS -> {
                        if (uiState.mySosHistory.isEmpty()) {
                            EmptyStatePlaceholder(
                                message = "No emergency SOS alerts in your local history.",
                                textColor = textColor,
                                subTextColor = subTextColor
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(AgapSpacing.sm)
                            ) {
                                items(uiState.mySosHistory, key = { "my_sos_${it.reportUuid}" }) { report ->
                                    LocalSosCard(
                                        report = report,
                                        emergencyTypes = emergencyTypes,
                                        isCitizen = false,
                                        cardBg = cardBg,
                                        borderCol = borderCol,
                                        textColor = textColor,
                                        subTextColor = subTextColor,
                                        onOpenIncidentTimeline = report
                                            .serverIncidentId
                                            ?.takeIf { incidentId ->
                                                incidentId > 0L &&
                                                    report.syncState.equals(
                                                        "SYNCED",
                                                        ignoreCase = true
                                                    )
                                            }
                                            ?.let { incidentId ->
                                                { onNavigateToDetail(incidentId.toString()) }
                                            }
                                    )
                                }
                                item { Spacer(modifier = Modifier.height(AgapSpacing.lg + BottomBarRise)) }
                            }
                        }
                    }
                    selectedTab == SentTab.QUEUE -> {
                        if (uiState.meshQueue.isEmpty() && uiState.waitingUploads.isEmpty()) {
                            EmptyStatePlaceholder(
                                message = "Nothing is waiting to be sent.",
                                textColor = textColor,
                                subTextColor = subTextColor
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(AgapSpacing.sm)
                            ) {
                                items(uiState.meshQueue, key = { "mesh_queue_${it.queueId}" }) { queued ->
                                    MeshQueueCard(
                                        packet = queued,
                                        cardBg = cardBg,
                                        borderCol = borderCol,
                                        textColor = textColor,
                                        subTextColor = subTextColor,
                                        onRelayNow = { viewModel.retryMeshQueueNow(queued.queueId) }
                                    )
                                }
                                items(uiState.waitingUploads, key = { "upload_${it.packetHash}" }) { packet ->
                                    PendingPacketCard(
                                        packet = packet,
                                        cardBg = cardBg,
                                        borderCol = borderCol,
                                        textColor = textColor,
                                        subTextColor = subTextColor,
                                        onRelay = { viewModel.retryViaMesh(packet) },
                                        onDelete = {
                                            question = deleteWaitingSosQuestion { viewModel.deletePendingPacket(packet.packetHash) }
                                        }
                                    )
                                }
                                item { Spacer(modifier = Modifier.height(AgapSpacing.lg + BottomBarRise)) }
                            }
                        }
                    }
                    selectedTab == SentTab.RELAYED -> {
                        if (uiState.relayedEvents.isEmpty()) {
                            EmptyStatePlaceholder(
                                message = "No mesh packets relayed by this device.",
                                textColor = textColor,
                                subTextColor = subTextColor
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(AgapSpacing.sm)
                            ) {
                                items(uiState.relayedEvents, key = { "relayed_evt_${it.id}" }) { event ->
                                    RelayedEventCard(
                                        event = event,
                                        cardBg = cardBg,
                                        borderCol = borderCol,
                                        textColor = textColor,
                                        subTextColor = subTextColor
                                    )
                                }
                                item { Spacer(modifier = Modifier.height(AgapSpacing.lg + BottomBarRise)) }
                            }
                        }
                    }
                }
            }
        }
    }

    // Detail Dialogs
    selectedAnnouncement?.let { ann ->
        AlertDialog(
            onDismissRequest = { selectedAnnouncement = null },
            confirmButton = {
                TextButton(onClick = { selectedAnnouncement = null }, colors = AgapButtonColors.text) {
                    Text("CLOSE")
                }
            },
            title = { Text(ann.title, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(ann.message, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(AgapSpacing.md))
                    val receivedAt = remember(ann.createdAt) {
                        SimpleDateFormat("HH:mm - MMM dd", Locale.getDefault()).format(Date(ann.createdAt))
                    }
                    Text(
                        text = "Received at: $receivedAt",
                        style = MaterialTheme.typography.labelSmall,
                        color = subTextColor
                    )
                }
            },
            shape = AgapShape.lg,
            containerColor = cardBg
        )
    }

    selectedAlert?.let { alert ->
        AlertDialog(
            onDismissRequest = { selectedAlert = null },
            confirmButton = {
                TextButton(onClick = { selectedAlert = null }) {
                    Text("CLOSE", color = AgapStatus.action, fontWeight = FontWeight.Bold)
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val severityColor = when {
                        alert.hasEnded() -> subTextColor
                        alert.severity.uppercase() in setOf("EMERGENCY", "CRITICAL") -> RedPrimary
                        alert.severity.equals("WARNING", ignoreCase = true) -> AmberWarning
                        else -> BlueMedical
                    }
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(severityColor)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(alert.title, fontWeight = FontWeight.Black)
                }
            },
            text = {
                Column {
                    if (alert.hasEnded()) {
                        Text(
                            "This alert has ended.",
                            modifier = Modifier.padding(bottom = AgapSpacing.sm),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = subTextColor
                        )
                    }
                    Text(alert.body, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(AgapSpacing.lg))
                    HorizontalDivider(color = borderCol.copy(alpha = 0.5f))
                    Spacer(Modifier.height(AgapSpacing.md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("AUTHOR", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                            Text(alert.authorName ?: "Emergency Command", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("PUBLISHED", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                            val publishedAt = remember(alert.publishedAt) {
                                SimpleDateFormat("HH:mm - MMM dd", Locale.getDefault()).format(Date(alert.publishedAt))
                            }
                            Text(
                                publishedAt,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            },
            shape = AgapShape.xl,
            containerColor = cardBg
        )
    }
}

@Composable
private fun MeshQueueCard(
    packet: RelayQueueEntity,
    cardBg: Color,
    borderCol: Color,
    textColor: Color,
    subTextColor: Color,
    onRelayNow: () -> Unit
) {
    val decoded = remember(packet.payloadBytesHex) {
        BleMeshPacketCodec.decode(packet.payloadBytesHex.hexToBytesOrNull())
    }
    // Replies and status updates have no emergency type.
    val emergencyLabel = decoded?.emergencyType?.takeIf { it.isNotBlank() && it != "UNKNOWN" }
        ?: packet.packetType.substringBefore(':')
    val created = remember(packet.createdAtMs) {
        SimpleDateFormat("HH:mm:ss - MMM dd, yyyy", Locale.getDefault()).format(Date(packet.createdAtMs))
    }
    val expires = remember(packet.expiryMs) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(packet.expiryMs))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AgapShape.md)
            .border(width = 1.dp, color = borderCol, shape = AgapShape.md),
        colors = CardDefaults.cardColors(containerColor = cardBg)
    ) {
        Column(modifier = Modifier.padding(AgapSpacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = emergencyLabel.uppercase(),
                    color = AgapStatus.action,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (packet.isOriginLocal) "MY LOCAL SOS QUEUE" else "PEER MESH RELAY QUEUE",
                    color = if (packet.isOriginLocal) AgapStatus.action else AgapStatus.info,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(AgapSpacing.xs))
            Text(
                text = "Token: ${packet.transportToken}",
                color = textColor,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "${packet.packetType} • Hop ${packet.hopCount} • Priority ${packet.priority} • Attempts ${packet.advertiseCount}",
                color = subTextColor,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Queued: $created • Expiry: $expires",
                color = subTextColor,
                style = MaterialTheme.typography.bodySmall
            )

            Spacer(modifier = Modifier.height(AgapSpacing.sm))
            OutlinedButton(
                onClick = onRelayNow,
                shape = AgapShape.xs,
                modifier = Modifier.heightIn(min = 30.dp),
                colors = AgapButtonColors.outlined
            ) {
                Icon(
                    imageVector = Icons.Outlined.BluetoothSearching,
                    contentDescription = null,
                    tint = AgapStatus.action,
                    modifier = Modifier.width(12.dp).padding(end = AgapSpacing.xs)
                )
                Text("RETRY GATT RELAY", style = MaterialTheme.typography.labelSmall, color = AgapStatus.action)
            }
        }
    }
}

@Composable
private fun RelayedEventCard(
    event: com.travelingsalesman.agap.data.local.entity.MeshDeliveryEventEntity,
    cardBg: Color,
    borderCol: Color,
    textColor: Color,
    subTextColor: Color
) {
    val recordedStr = remember(event.recordedAt) {
        SimpleDateFormat("HH:mm:ss - MMM dd, yyyy", Locale.getDefault()).format(Date(event.recordedAt))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AgapShape.md)
            .border(width = 1.dp, color = borderCol, shape = AgapShape.md),
        colors = CardDefaults.cardColors(containerColor = cardBg)
    ) {
        Column(modifier = Modifier.padding(AgapSpacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "Success",
                        tint = AgapStatus.success,
                        modifier = Modifier.size(16.dp).padding(end = AgapSpacing.xs)
                    )
                    Text(
                        text = "SUCCESSFUL RELAY",
                        color = AgapStatus.success,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = event.packetType.uppercase(),
                    color = AgapStatus.info,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Spacer(modifier = Modifier.height(AgapSpacing.xs))

            Text(
                text = "Packet Hash: ${event.packetHash.take(20)}...",
                color = textColor,
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = "Destination Peer: ${event.deviceIdentifier ?: "Known Gateway Peer"}",
                color = subTextColor,
                style = MaterialTheme.typography.bodySmall
            )

            val hopText = event.hopCount?.let { "Hop Count: $it" } ?: "Relayed via GATT"
            val locText = if (event.latitude != null && event.longitude != null) {
                " | ${coordinateText(event.latitude, event.longitude, decimals = 4)}"
            } else ""
            Text(text = "$hopText$locText", color = subTextColor, style = MaterialTheme.typography.bodySmall)

            Spacer(modifier = Modifier.height(AgapSpacing.xs))
            Text(text = "Relayed at: $recordedStr", color = subTextColor, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun String.hexToBytesOrNull(): ByteArray {
    if (length % 2 != 0 || !matches(Regex("^[0-9a-fA-F]+$"))) return ByteArray(0)
    return runCatching {
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }.getOrDefault(ByteArray(0))
}

@Composable
private fun PendingPacketCard(
    packet: PendingPacketEntity,
    cardBg: Color,
    borderCol: Color,
    textColor: Color,
    subTextColor: Color,
    onRelay: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AgapShape.md)
            .border(width = 1.dp, color = borderCol, shape = AgapShape.md),
        colors = CardDefaults.cardColors(containerColor = cardBg)
    ) {
        Column(modifier = Modifier.padding(AgapSpacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val badgeColor = textColorForAccent(EmergencyType.fromCode(packet.emergencyType).color)
                Text(
                    text = packet.emergencyType.uppercase(),
                    color = badgeColor,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = if (packet.hopCount > 0) "GATT RELAY (Hop ${packet.hopCount})" else "QUEUED FOR DELIVERY",
                    color = AgapStatus.info,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(AgapSpacing.xs))

            Text(
                text = "Target ID: ${packet.targetId}",
                color = textColor,
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = "Hash: ${packet.packetHash.take(18)}... | ${coordinateText(packet.latitude, packet.longitude, decimals = 4)}",
                color = subTextColor,
                style = MaterialTheme.typography.bodySmall
            )

            Spacer(modifier = Modifier.height(AgapSpacing.xs))

            val dateStr = remember(packet.timestamp) {
                SimpleDateFormat("HH:mm:ss - MMM dd, yyyy", Locale.getDefault()).format(Date(packet.timestamp))
            }
            Text(text = "Created: $dateStr", color = subTextColor, style = MaterialTheme.typography.bodySmall)

            Spacer(modifier = Modifier.height(AgapSpacing.sm))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onRelay,
                    shape = AgapShape.xs,
                    modifier = Modifier.weight(1f, fill = false).heightIn(min = 30.dp),
                    colors = AgapButtonColors.outlined
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BluetoothSearching,
                        contentDescription = null,
                        tint = AgapStatus.action,
                        modifier = Modifier.width(12.dp).padding(end = AgapSpacing.xs)
                    )
                    Text("RETRY GATT RELAY", style = MaterialTheme.typography.labelSmall, color = AgapStatus.action)
                }

                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Delete",
                        tint = subTextColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
