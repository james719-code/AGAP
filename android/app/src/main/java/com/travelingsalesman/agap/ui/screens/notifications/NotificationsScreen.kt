package com.travelingsalesman.agap.ui.screens.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.travelingsalesman.agap.ui.components.StatusBadge
import com.travelingsalesman.agap.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

enum class NotificationTab {
    NOTIFICATIONS, QUEUE, SENT, RELAYED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    onNavigateBack: () -> Unit,
    onNavigateToIncident: (String) -> Unit,
    viewModel: NotificationsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val emergencyTypes by viewModel.emergencyTypes.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    
    val isCitizen = uiState.userRole.uppercase() == "CITIZEN"
    
    val tabs = remember(isCitizen) {
        if (isCitizen) {
            listOf(NotificationTab.SENT, NotificationTab.QUEUE, NotificationTab.RELAYED)
        } else {
            NotificationTab.entries.toList()
        }
    }
    
    var selectedTab by remember(tabs) { mutableStateOf(tabs.first()) }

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

    Scaffold(
        topBar = {
            AgapTopBar(
                title = if (isCitizen) "My activity" else "Notifications",
                showBackButton = true,
                onBackClick = onNavigateBack,
                notificationCount = uiState.notifications.count { !it.isRead },
                pendingPacketCount = uiState.pendingPackets.size,
                actions = {
                    val hasUnread = uiState.notifications.any { !it.isRead } ||
                        (!isCitizen && uiState.adminAlerts.any { !it.isRead && !it.hasEnded() })
                    if (hasUnread) IconButton(onClick = viewModel::markAllAsRead) {
                        Icon(Icons.Outlined.DoneAll, contentDescription = "Mark all as read")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = AgapSpacing.lg)
            ) {
                AgapPageIntro(
                    title = if (isCitizen) "Your emergency activity" else "Notifications",
                    description = if (isCitizen) "Track your alerts and see what’s waiting to be delivered."
                        else "Review incoming updates and relay activity.",
                    modifier = Modifier.padding(top = AgapSpacing.lg)
                )
                // Delivery summary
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

                        val totalQueued = uiState.meshQueue.size + uiState.pendingPackets.size
                        val totalRelayed = (uiState.relayedPackets.size + uiState.relayedPacketHashes.size).coerceAtLeast(uiState.relayedCount)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            if (!isCitizen) {
                                MetricItem("Unread", "${uiState.notifications.count { !it.isRead }}", AgapStatus.action, subTextColor)
                            }
                            MetricItem("Queued", "$totalQueued", AgapStatus.warning, subTextColor)
                            MetricItem("My SOS", "${uiState.mySosHistory.size}", AgapStatus.action, subTextColor)
                            MetricItem("Relayed", "$totalRelayed", AgapStatus.info, subTextColor)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(AgapSpacing.md))

                // Primary Tab Navigation
                PrimaryTabRow(
                    selectedTabIndex = tabs.indexOf(selectedTab),
                    containerColor = bgColor,
                    contentColor = AgapStatus.action,
                    indicator = {
                        TabRowDefaults.PrimaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabs.indexOf(selectedTab)),
                            color = AgapStatus.action
                        )
                    },
                    divider = { HorizontalDivider(color = borderCol.copy(alpha = 0.5f)) }
                ) {
                    tabs.forEach { tab ->
                        val isSelected = selectedTab == tab
                        // The text slot has 16 dp of padding on both sides, so "RELAYED" broke in two.
                        Tab(
                            selected = isSelected,
                            onClick = { selectedTab = tab },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            LimitTextSize(1.3f) {
                                Text(
                                    text = when (tab) {
                                        NotificationTab.NOTIFICATIONS -> "ALERTS"
                                        NotificationTab.QUEUE -> "QUEUE"
                                        NotificationTab.SENT -> "MY SOS"
                                        NotificationTab.RELAYED -> "RELAYED"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isSelected) AgapStatus.action else subTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(AgapSpacing.md))

                // Tab Content Display
                when (selectedTab) {
                    NotificationTab.NOTIFICATIONS -> {
                        if (uiState.notifications.isEmpty() && uiState.adminAlerts.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = AgapSpacing.section + AgapSpacing.md),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Text(
                                    text = "No alerts or notifications recorded.",
                                    color = subTextColor,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = AgapSpacing.lg),
                                verticalArrangement = Arrangement.spacedBy(AgapSpacing.md)
                            ) {
                                if (uiState.adminAlerts.isNotEmpty()) {
                                    item {
                                        Text(
                                            text = "OFFICIAL BROADCASTS",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AgapStatus.action,
                                            letterSpacing = 1.sp,
                                            modifier = Modifier.padding(top = AgapSpacing.md, bottom = AgapSpacing.xs)
                                        )
                                    }

                                    items(uiState.adminAlerts, key = { "admin_${it.id}" }) { alert ->
                                        AdminAlertCard(
                                            alert = alert,
                                            textColor = textColor,
                                            subTextColor = subTextColor,
                                            onClick = { viewModel.markAlertAsRead(alert.id) }
                                        )
                                    }
                                }

                                if (uiState.notifications.isNotEmpty()) {
                                    item {
                                        Text(
                                            text = "NOTIFICATIONS & UPDATES",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AgapStatus.action,
                                            letterSpacing = 1.sp,
                                            modifier = Modifier.padding(top = AgapSpacing.md, bottom = AgapSpacing.xs)
                                        )
                                    }

                                    items(uiState.notifications, key = { "pers_${it.id}" }) { notification ->
                                        NotificationCard(
                                            notification = notification,
                                            onClick = {
                                                viewModel.markAsRead(notification.id)
                                                notification.referenceId?.let { incidentId ->
                                                    onNavigateToIncident(incidentId)
                                                }
                                            }
                                        )
                                    }
                                }
                                
                                item {
                                    Spacer(modifier = Modifier.height(AgapSpacing.md))
                                    AdminInfoBox(subTextColor = subTextColor)
                                }
                            }
                        }
                    }
                    NotificationTab.QUEUE -> {
                        if (uiState.meshQueue.isEmpty() && uiState.pendingPackets.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = AgapSpacing.section + AgapSpacing.md),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Text(
                                    text = "No packets currently queued.",
                                    color = subTextColor,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = AgapSpacing.lg),
                                verticalArrangement = Arrangement.spacedBy(AgapSpacing.md)
                            ) {
                                if (uiState.meshQueue.isNotEmpty()) {
                                    item {
                                        Row(
                                            modifier = Modifier.fillMaxWidth()
                                                .padding(vertical = AgapSpacing.xs),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "ACTIVE GATT MESH QUEUE",
                                                modifier = Modifier.weight(1f),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = AgapStatus.warning
                                            )
                                            TextButton(
                                                onClick = { question = deleteAllWaitingQuestion(viewModel::clearMeshQueue) },
                                                colors = AgapButtonColors.text
                                            ) {
                                                Text("CLEAR QUEUE", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }

                                    items(uiState.meshQueue, key = { "mesh_queue_${it.queueId}" }) { queued ->
                                        MeshQueueCard(
                                            packet = queued,
                                            cardBg = cardBg,
                                            borderCol = borderCol,
                                            textColor = textColor,
                                            subTextColor = subTextColor,
                                            onRelayNow = { viewModel.retryMeshQueueNow(queued.queueId) },
                                            onDelete = {
                                                question = deleteQueuedAlertQuestion(queued.isOriginLocal) {
                                                    viewModel.deleteMeshQueueItem(queued.queueId)
                                                }
                                            }
                                        )
                                    }
                                }

                                if (uiState.pendingPackets.isNotEmpty()) {
                                    item {
                                        Text(
                                            "PENDING OUTBOUND PACKETS",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = AgapStatus.info,
                                            modifier = Modifier.padding(
                                                top = AgapSpacing.md,
                                                bottom = AgapSpacing.xs
                                            )
                                        )
                                    }

                                    items(uiState.pendingPackets, key = { "packet_${it.packetHash}" }) { packet ->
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
                                }
                            }
                        }
                    }
                    NotificationTab.SENT -> {
                        // The bell counts these, and a citizen has no other list of them.
                        val newUpdates = if (isCitizen) uiState.notifications.filter { !it.isRead } else emptyList()
                        if (uiState.mySosHistory.isEmpty() && newUpdates.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = AgapSpacing.section + AgapSpacing.md),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Text(
                                    text = "No personal SOS alerts sent.",
                                    color = subTextColor,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = AgapSpacing.lg),
                                verticalArrangement = Arrangement.spacedBy(AgapSpacing.md)
                            ) {
                                if (newUpdates.isNotEmpty()) {
                                    item {
                                        Text(
                                            text = "NEW UPDATES",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AgapStatus.action,
                                            letterSpacing = 1.sp,
                                            modifier = Modifier.padding(top = AgapSpacing.xs)
                                        )
                                    }
                                    items(newUpdates, key = { "update_${it.id}" }) { notification ->
                                        NotificationCard(
                                            notification = notification,
                                            onClick = {
                                                viewModel.markAsRead(notification.id)
                                                notification.referenceId?.let(onNavigateToIncident)
                                            }
                                        )
                                    }
                                }
                                items(uiState.mySosHistory, key = { "sos_${it.reportUuid}" }) { report ->
                                    LocalSosCard(
                                        report = report,
                                        emergencyTypes = emergencyTypes,
                                        relayedReply = uiState.relayedReplies[report.transportToken],
                                        isCitizen = isCitizen,
                                        cardBg = cardBg,
                                        borderCol = borderCol,
                                        textColor = textColor,
                                        subTextColor = subTextColor,
                                        onOpenIncidentTimeline = report.serverIncidentId?.let { id ->
                                            { onNavigateToIncident(id.toString()) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                    NotificationTab.RELAYED -> {
                        if (uiState.relayedPackets.isEmpty() && uiState.relayedPacketHashes.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = AgapSpacing.section + AgapSpacing.md),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Text(
                                    text = "No mesh packets relayed yet.",
                                    color = subTextColor,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = AgapSpacing.lg),
                                verticalArrangement = Arrangement.spacedBy(AgapSpacing.md)
                            ) {
                                if (uiState.relayedPackets.isNotEmpty()) {
                                    items(uiState.relayedPackets, key = { "relayed_${it.packetHash}" }) { packet ->
                                        PendingPacketCard(
                                            packet = packet,
                                            cardBg = cardBg,
                                            borderCol = borderCol,
                                            textColor = textColor,
                                            subTextColor = subTextColor,
                                            deliveredToPeer = true,
                                            onRelay = {},
                                            onDelete = {
                                                question = deleteWaitingSosQuestion { viewModel.deletePendingPacket(packet.packetHash) }
                                            }
                                        )
                                    }
                                }

                                if (uiState.relayedPacketHashes.isNotEmpty()) {
                                    item {
                                        Text(
                                            "RECENTLY RELAYED PACKET HASHES",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AgapStatus.success,
                                            modifier = Modifier.padding(
                                                top = AgapSpacing.md,
                                                bottom = AgapSpacing.xs
                                            )
                                        )
                                    }

                                    items(uiState.relayedPacketHashes) { hash ->
                                        RelayedPacketItem(hash)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RelayedPacketItem(hash: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AgapShape.md,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.1f),
        border = androidx.compose.foundation.BorderStroke(0.5.dp, GreenOnline.copy(alpha = 0.2f))
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = AgapSpacing.md,
                vertical = AgapSpacing.sm
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.CheckCircle, null, tint = AgapStatus.success, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(AgapSpacing.md))
            Text(
                text = "Packet #$hash",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MeshQueueCard(
    packet: RelayQueueEntity,
    cardBg: Color,
    borderCol: Color,
    textColor: Color,
    subTextColor: Color,
    onRelayNow: () -> Unit,
    onDelete: () -> Unit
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
                val badgeColor = textColorForAccent(EmergencyType.fromCode(emergencyLabel).color)
                Text(
                    text = emergencyLabel.uppercase(),
                    color = badgeColor,
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    text = if (packet.isOriginLocal) "LOCAL BLE QUEUE" else "MESH RELAY QUEUE",
                    color = AgapStatus.info,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Spacer(modifier = Modifier.height(AgapSpacing.xs))
            Text(
                text = "Token: ${packet.transportToken}",
                color = textColor,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "${packet.packetType} • Hop ${packet.hopCount} • Attempts ${packet.advertiseCount}",
                color = subTextColor,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Queued: $created • expires $expires",
                color = subTextColor,
                style = MaterialTheme.typography.bodySmall
            )

            Spacer(modifier = Modifier.height(AgapSpacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onRelayNow,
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
                        contentDescription = "Delete queue item",
                        tint = subTextColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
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
    deliveredToPeer: Boolean = false,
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
                    style = MaterialTheme.typography.labelMedium
                )

                Text(
                    text = when {
                        deliveredToPeer -> "DELIVERED TO PEER"
                        packet.hopCount > 0 -> "GATT RELAY (Hop ${packet.hopCount})"
                        else -> "QUEUED FOR DELIVERY"
                    },
                    color = if (deliveredToPeer) AgapStatus.success else AgapStatus.info,
                    style = MaterialTheme.typography.labelSmall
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
                if (!deliveredToPeer) {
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
                } else {
                    Text(
                        text = "Peer ACK confirmed",
                        color = AgapStatus.success,
                        style = MaterialTheme.typography.labelSmall
                    )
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

@Composable
private fun NotificationCard(
    notification: NotificationEntity,
    onClick: () -> Unit
) {
    val icon = when (notification.type) {
        "DISPATCH", "DISPATCH_ASSIGNMENT", "UNIT_DISPATCHED" -> Icons.Outlined.NearMe
        "STATUS_CHANGE", "INCIDENT_STATUS_UPDATE", "INCIDENT_STATUS_UPDATED" -> Icons.Outlined.Info
        "ALERT" -> Icons.Outlined.Warning
        else -> Icons.Outlined.Notifications
    }
    val color = if (notification.isRead) MaterialTheme.colorScheme.onSurfaceVariant else AgapStatus.action

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = AgapShape.xl,
        colors = CardDefaults.cardColors(
            containerColor = if (notification.isRead) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        border = if (notification.isRead) null else androidx.compose.foundation.BorderStroke(1.dp, RedPrimary.copy(alpha = 0.2f))
    ) {
        Row(
            modifier = Modifier.padding(AgapSpacing.lg),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            }
            
            Spacer(Modifier.width(AgapSpacing.md))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = notification.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (notification.isRead) FontWeight.Normal else FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = notification.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(AgapSpacing.xs))
                val timeStr = remember(notification.createdAt) {
                    SimpleDateFormat("HH:mm • MMM d", Locale.getDefault()).format(Date(notification.createdAt))
                }
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!notification.isRead) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(RedPrimary)
                )
            }
        }
    }
}
