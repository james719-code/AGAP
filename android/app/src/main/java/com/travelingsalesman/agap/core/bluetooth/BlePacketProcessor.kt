package com.travelingsalesman.agap.core.bluetooth

import com.travelingsalesman.agap.data.local.dao.AdminAlertDao
import com.travelingsalesman.agap.data.local.dao.IncidentDao
import com.travelingsalesman.agap.data.local.dao.MeshDeliveryEventDao
import com.travelingsalesman.agap.data.local.dao.MessageDao
import com.travelingsalesman.agap.data.local.dao.PredefinedMessageDao
import com.travelingsalesman.agap.data.local.dao.PendingPacketDao
import com.travelingsalesman.agap.data.local.dao.RelayDao
import com.travelingsalesman.agap.data.local.dao.ReportDao
import com.travelingsalesman.agap.data.local.entity.AdminAlertEntity
import com.travelingsalesman.agap.data.local.entity.IncidentEntity
import com.travelingsalesman.agap.data.local.entity.IncidentMessageEntity
import com.travelingsalesman.agap.data.local.entity.MeshDeliveryEventEntity
import com.travelingsalesman.agap.data.local.entity.PendingPacketEntity
import com.travelingsalesman.agap.data.local.entity.SeenMeshPacketEntity
import com.travelingsalesman.agap.core.notification.EmergencyNotificationCoordinator
import com.travelingsalesman.agap.core.notification.AdminAlertNotificationCoordinator
import com.travelingsalesman.agap.domain.model.LocationSource
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BlePacketProcessor @Inject constructor(
    private val relayDao: RelayDao,
    private val incidentDao: IncidentDao,
    private val adminAlertDao: AdminAlertDao,
    private val reportDao: ReportDao,
    private val pendingPacketDao: PendingPacketDao,
    private val meshDeliveryEventDao: MeshDeliveryEventDao,
    private val messageDao: MessageDao,
    private val predefinedMessageDao: PredefinedMessageDao,
    private val relayScheduler: BleRelayScheduler,
    private val visibilityPolicy: BleVisibilityPolicy,
    private val emergencyNotifications: EmergencyNotificationCoordinator,
    private val adminAlertNotifications: AdminAlertNotificationCoordinator
) {
    private val receiveMutex = Mutex()

    suspend fun processIncomingPacket(
        data: ByteArray,
        userRole: UserRole = UserRole.CITIZEN,
        userAgencyType: String? = null,
        sourcePeerId: String? = null
    ): BleMeshPacket? = receiveMutex.withLock {
        processIncomingPacketLocked(data, userRole, userAgencyType, sourcePeerId)
    }

    /**
     * All transports enter this method through receiveMutex. Nearby P2P_CLUSTER
     * may invoke callbacks from several peers concurrently, while the raw GATT
     * fallback can also receive at the same time. Serializing this critical
     * section prevents duplicate-check / persistence races.
     */
    private suspend fun processIncomingPacketLocked(
        data: ByteArray,
        userRole: UserRole,
        userAgencyType: String?,
        sourcePeerId: String?
    ): BleMeshPacket? {
        val packet = BleMeshPacketCodec.decode(data) ?: run {
            BleMeshLog.w("PROCESS_DECODE_REJECTED", "bytes" to data.size)
            return null
        }
        if (packet.hopCount >= BleRelayScheduler.MAX_HOP) {
            BleMeshLog.w(
                "PROCESS_HOP_LIMIT_DROP",
                "token" to BleMeshLog.token(packet.transportTokenHex),
                "type" to packet.packetType.name,
                "hop" to packet.hopCount
            )
            return null
        }
        if (isExpired(packet)) {
            BleMeshLog.w(
                "PROCESS_EXPIRED_DROP",
                "token" to BleMeshLog.token(packet.transportTokenHex),
                "type" to packet.packetType.name,
                "slot" to packet.creationTimeSlot
            )
            return null
        }

        val tokenHex = packet.transportTokenHex
        val identity = packet.seenIdentity()
        val now = System.currentTimeMillis()
        val seen = relayDao.getSeenPacket(tokenHex, identity)

        if (seen != null) {
            BleMeshLog.d(
                "PROCESS_DUPLICATE_DROP",
                "token" to BleMeshLog.token(tokenHex),
                "identity" to identity,
                "hop" to packet.hopCount,
                "highestHop" to seen.highestHop
            )
            // Repeated Android scan callbacks are normal. Update freshness, but do not
            // create another incident or relay row for the same logical packet.
            relayDao.insertSeenPacket(
                seen.copy(
                    highestHop = maxOf(seen.highestHop, packet.hopCount),
                    lastSeenMs = now
                )
            )
            return null
        }

        if (packet.packetType == BleMeshPacketType.SOS && isSupersededSos(packet)) {
            BleMeshLog.d(
                "PROCESS_SUPERSEDED_SOS_DROP",
                "token" to BleMeshLog.token(tokenHex),
                "slot" to packet.creationTimeSlot
            )
            // Remember it so the sender gets an acknowledgement and stops retrying.
            relayDao.insertSeenPacket(
                SeenMeshPacketEntity(
                    transportToken = tokenHex,
                    packetType = identity,
                    highestHop = packet.hopCount,
                    firstSeenMs = now,
                    lastSeenMs = now,
                    expiryMs = now + BleRelayScheduler.SOS_REPORT_TTL_MS,
                    deliveryState = "SUPERSEDED"
                )
            )
            return null
        }

        if (relayDao.isTokenTerminal(tokenHex) && packet.packetType != BleMeshPacketType.STATUS) {
            BleMeshLog.d(
                "PROCESS_TERMINAL_TOKEN_DROP",
                "token" to BleMeshLog.token(tokenHex),
                "type" to packet.packetType.name
            )
            return null
        }

        val ttlMs = if (
            packet.packetType == BleMeshPacketType.ACK || packet.packetType == BleMeshPacketType.STATUS
        ) {
            BleRelayScheduler.ACK_STATUS_TTL_MS
        } else {
            BleRelayScheduler.SOS_REPORT_TTL_MS
        }

        BleMeshLog.i(
            "PROCESS_ACCEPT",
            "token" to BleMeshLog.token(tokenHex),
            "identity" to identity,
            "hop" to packet.hopCount,
            "role" to userRole.name,
            "agency" to (userAgencyType ?: "none")
        )

        relayDao.insertSeenPacket(
            SeenMeshPacketEntity(
                transportToken = tokenHex,
                packetType = identity,
                highestHop = packet.hopCount,
                firstSeenMs = now,
                lastSeenMs = now,
                expiryMs = now + ttlMs,
                deliveryState = "RECEIVED"
            )
        )

        meshDeliveryEventDao.insertEvent(
            MeshDeliveryEventEntity(
                packetHash = tokenHex,
                packetType = packet.packetType.name,
                eventType = "RECEIVED",
                // Persist the stable source node when the transport knows it. This
                // lets the next relay hop avoid immediately bouncing back to sender.
                deviceIdentifier = sourcePeerId ?: tokenHex,
                latitude = packet.latitude.takeIf { packet.packetType == BleMeshPacketType.SOS || packet.packetType == BleMeshPacketType.INCIDENT_REPORT },
                longitude = packet.longitude.takeIf { packet.packetType == BleMeshPacketType.SOS || packet.packetType == BleMeshPacketType.INCIDENT_REPORT },
                hopCount = packet.hopCount
            )
        )

        when (packet.packetType) {
            BleMeshPacketType.SOS,
            BleMeshPacketType.INCIDENT_REPORT -> processEmergencyPacket(packet, userRole, userAgencyType, now)

            BleMeshPacketType.ACK,
            BleMeshPacketType.STATUS -> processResponsePacket(packet)

            BleMeshPacketType.ANNOUNCEMENT -> processAnnouncementPacket(packet, now)
        }

        if (packet.hopCount < BleRelayScheduler.MAX_HOP) {
            val nextHopPacket = packet.copy(hopCount = packet.hopCount + 1)
            val relayBytes = encodeRelayPacket(nextHopPacket)
            if (relayBytes != null) {
                val relayQueueId = relayScheduler.enqueueForRelay(nextHopPacket, relayBytes, isOriginLocal = false)
                BleMeshLog.i(
                    "PROCESS_RELAY_QUEUED",
                    "token" to BleMeshLog.token(tokenHex),
                    "type" to nextHopPacket.packetType.name,
                    "status" to nextHopPacket.statusCode,
                    "hop" to nextHopPacket.hopCount,
                    "queueId" to relayQueueId
                )
                meshDeliveryEventDao.insertEvent(
                    MeshDeliveryEventEntity(
                        packetHash = tokenHex,
                        packetType = packet.packetType.name,
                        eventType = "RELAY_QUEUED",
                        deviceIdentifier = tokenHex,
                        latitude = packet.latitude.takeIf { packet.packetType == BleMeshPacketType.SOS || packet.packetType == BleMeshPacketType.INCIDENT_REPORT },
                        longitude = packet.longitude.takeIf { packet.packetType == BleMeshPacketType.SOS || packet.packetType == BleMeshPacketType.INCIDENT_REPORT },
                        hopCount = nextHopPacket.hopCount
                    )
                )
            }
        }

        return packet
    }

    private suspend fun processEmergencyPacket(
        packet: BleMeshPacket,
        userRole: UserRole,
        userAgencyType: String?,
        now: Long
    ) {
        val tokenHex = packet.transportTokenHex
        val isOwnReport = reportDao.getReportByToken(tokenHex) != null
        BleMeshLog.d(
            "EMERGENCY_PACKET_PROCESS",
            "token" to BleMeshLog.token(tokenHex),
            "own" to isOwnReport,
            "type" to packet.packetType.name,
            "emergency" to packet.emergencyType,
            "hop" to packet.hopCount
        )

        // Store a BLE-origin packet as a future gateway uplink candidate. In BLE-only
        // mode the network policy prevents this row from being uploaded; if the user
        // later switches to AUTO/Internet, the packet may bridge to the backend.
        val waitingUpload = if (isOwnReport) null else pendingPacketDao.getPacketByHash(tokenHex)
        val createdAtMs = MeshTimeSlot.createdAtMs(packet.creationTimeSlot, now)
        if (waitingUpload != null && packet.hasPosition()) {
            pendingPacketDao.insertPacket(
                waitingUpload.copy(
                    latitude = packet.latitude,
                    longitude = packet.longitude,
                    gpsAccuracy = packet.storedAccuracy(),
                    timestamp = createdAtMs,
                    hopCount = packet.hopCount,
                    originDeviceId = packet.originDeviceId ?: waitingUpload.originDeviceId,
                    // The server may accept this position even if it refused the last one.
                    priority = PendingPacketEntity.DEFAULT_PRIORITY
                )
            )
        } else if (!isOwnReport && waitingUpload == null) {
            pendingPacketDao.insertPacket(
                PendingPacketEntity(
                    packetHash = tokenHex,
                    incidentUuid = tokenHex,
                    packetUuid = tokenHex,
                    targetId = "BLE-BLE-BLE-BLE::$tokenHex",
                    emergencyType = packet.emergencyType,
                    latitude = packet.latitude,
                    longitude = packet.longitude,
                    gpsAccuracy = packet.storedAccuracy(),
                    // Lets the server ignore positions that arrive out of order.
                    timestamp = createdAtMs,
                    hopCount = packet.hopCount,
                    encryptedPayload = "BLE_MESH_V${packet.protocolVersion}_TOKEN_$tokenHex",
                    originDeviceId = packet.originDeviceId
                )
            )
            BleMeshLog.i(
                "GATEWAY_PACKET_STORED",
                "token" to BleMeshLog.token(tokenHex),
                "hop" to packet.hopCount,
                "internetDeferred" to true
            )
        }

        val shouldShow = visibilityPolicy.shouldShowInUi(
            userRole = userRole,
            isOwnReport = isOwnReport,
            emergencyType = packet.emergencyType,
            responderAgencyType = userAgencyType
        )

        if (!shouldShow) {
            BleMeshLog.d(
                "UI_VISIBILITY_DROP",
                "token" to BleMeshLog.token(tokenHex),
                "role" to userRole.name,
                "agency" to (userAgencyType ?: "none"),
                "emergency" to packet.emergencyType
            )
            return
        }

        val existingIncident = incidentDao.getIncidentByPacketHash(tokenHex)
        if (existingIncident == null) {
            incidentDao.addIncident(
                IncidentEntity(
                    incidentId = UUID.randomUUID().toString(),
                    targetId = "BLE-BLE-BLE-BLE::$tokenHex",
                    emergencyType = packet.emergencyType,
                    latitude = packet.latitude,
                    longitude = packet.longitude,
                    gpsAccuracy = packet.storedAccuracy(),
                    timestamp = now,
                    status = "RECEIVED",
                    description = "Received through AGAP BLE mesh • Token ${tokenHex.take(6)}",
                    packetHash = tokenHex,
                    channel = "BLE_MESH",
                    deliveryPath = "BLE_CLOUD_SHORTCUT",
                    senderDeviceId = "BLE_PEER",
                    isDirty = true
                )
            )
            BleMeshLog.i(
                "INCIDENT_CREATED_FROM_BLE",
                "token" to BleMeshLog.token(tokenHex),
                "emergency" to packet.emergencyType,
                "hop" to packet.hopCount
            )
            if (userRole == UserRole.ADMIN || userRole == UserRole.RESPONDER) {
                emergencyNotifications.recordRelayEmergency(
                    transportToken = packet.transportTokenHex,
                    emergencyType = packet.emergencyType,
                    hopCount = packet.hopCount
                )
            }
        } else if (existingIncident.status !in TERMINAL_STATUSES) {
            // A later relay may carry the same origin coordinates; only update when
            // they actually changed.
            if (packet.hasPosition() && (existingIncident.latitude != packet.latitude || existingIncident.longitude != packet.longitude)) {
                incidentDao.addIncident(
                    existingIncident.copy(
                        latitude = packet.latitude,
                        longitude = packet.longitude,
                        gpsAccuracy = packet.storedAccuracy(),
                        isDirty = true
                    )
                )
            }
        }
    }

    private suspend fun processResponsePacket(packet: BleMeshPacket) {
        val tokenHex = packet.transportTokenHex
        val predefined = predefinedMessageDao.getMessageByProtocolCode(packet.statusCode)
        val fallbackStatus = statusName(packet)
        val incidentStatus = predefined?.code?.let(::incidentStatusForCatalogCode) ?: fallbackStatus
        val messageText = predefined?.messageText ?: fallbackStatus.replace('_', ' ').lowercase()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

        BleMeshLog.i(
            "RESPONSE_PACKET_PROCESS",
            "token" to BleMeshLog.token(tokenHex),
            "type" to packet.packetType.name,
            "statusCode" to packet.statusCode,
            "catalogCode" to (predefined?.code ?: "unknown"),
            "status" to incidentStatus,
            "hop" to packet.hopCount
        )

        val existingIncident = incidentDao.getIncidentByPacketHash(tokenHex) ?: addIncidentForOwnReport(tokenHex)
        if (existingIncident != null) {
            // The compact relay carries only token + protocol code. Resolve the
            // human-readable text from the server catalog cached in Room.
            messageDao.insertMessage(
                IncidentMessageEntity(
                    id = "mesh:$tokenHex:${packet.packetType.name}:${packet.statusCode}",
                    incidentId = existingIncident.incidentId,
                    senderName = "AGAP Relay",
                    senderRole = "COMMAND",
                    messageContent = messageText,
                    messageType = predefined?.messageType ?: packet.packetType.name,
                    createdAt = System.currentTimeMillis(),
                    predefinedMessageId = predefined?.id?.toLong(),
                    predefinedCode = predefined?.code,
                    protocolCode = packet.statusCode,
                    channel = "MESH",
                    deliveryState = "RECEIVED"
                )
            )
            if (reportDao.getReportByToken(tokenHex) != null) {
                emergencyNotifications.showReplyToOwnSos(tokenHex, messageText)
            }

            if (
                incidentStatus != "RECEIVED" &&
                shouldAdvanceIncidentStatus(existingIncident.status, incidentStatus)
            ) {
                incidentDao.updateIncidentStatus(existingIncident.incidentId, incidentStatus)
                BleMeshLog.i(
                    "INCIDENT_STATUS_UPDATED_FROM_MESH_REPLY",
                    "token" to BleMeshLog.token(tokenHex),
                    "from" to existingIncident.status,
                    "status" to incidentStatus
                )
            }
        } else {
            BleMeshLog.d(
                "RESPONSE_WITHOUT_LOCAL_INCIDENT",
                "token" to BleMeshLog.token(tokenHex),
                "status" to incidentStatus
            )
        }

        if (incidentStatus in TERMINAL_STATUSES) {
            relayDao.markTokenTerminal(tokenHex, incidentStatus)
            relayDao.removeTokenFromQueue(tokenHex)
            BleMeshLog.i(
                "TOKEN_TERMINAL",
                "token" to BleMeshLog.token(tokenHex),
                "status" to incidentStatus
            )
            
            // If it's a CANCELLED status, also check if it applies to an admin alert
            if (incidentStatus == "CANCELLED") {
                val alert = adminAlertDao.getAlertByUuid(tokenHex)
                if (alert != null) {
                    adminAlertDao.insertAlerts(listOf(alert.copy(isActive = false)))
                    BleMeshLog.i("ADMIN_ALERT_CANCELLED_VIA_MESH", "token" to BleMeshLog.token(tokenHex))
                }
            }
        }

        meshDeliveryEventDao.insertEvent(
            MeshDeliveryEventEntity(
                packetHash = tokenHex,
                packetType = packet.packetType.name,
                eventType = "TARGET_REACHED",
                deviceIdentifier = tokenHex,
                hopCount = packet.hopCount
            )
        )
    }

    /**
     * An SOS sent offline is only a report on this phone until the server lists it. The reply can
     * come first, over the mesh, and needs an incident to be shown with. The server's copy later
     * replaces this one, because both have the same logical ID.
     */
    private suspend fun addIncidentForOwnReport(tokenHex: String): IncidentEntity? {
        val report = reportDao.getReportByToken(tokenHex) ?: return null
        val incident = IncidentEntity(
            incidentId = UUID.randomUUID().toString(),
            targetId = "BLE-BLE-BLE-BLE::$tokenHex",
            emergencyType = report.emergencyType,
            latitude = report.latitude ?: 0.0,
            longitude = report.longitude ?: 0.0,
            gpsAccuracy = report.gpsAccuracyMeters?.toDouble() ?: 0.0,
            timestamp = report.observedTimestampMs,
            status = "RECEIVED",
            description = report.description.ifBlank { null },
            packetHash = tokenHex,
            serverIncidentId = report.serverIncidentId,
            channel = "BLE_MESH",
            deliveryPath = "BLE_CLOUD_SHORTCUT"
        )
        incidentDao.addIncident(incident)
        return incident
    }

    private fun incidentStatusForCatalogCode(code: String): String? = when (code.uppercase()) {
        "SOS_RECEIVED" -> "ACKNOWLEDGED"
        "HELP_EN_ROUTE" -> "EN_ROUTE"
        "RESCUE_DISPATCHED" -> "DISPATCHED"
        "MEDIC_DEPLOYED" -> "DISPATCHED"
        "FIRE_RESPONSE" -> "EN_ROUTE"
        "UNIT_EN_ROUTE" -> "EN_ROUTE"
        "UNIT_ARRIVING" -> "ON_SCENE"
        "INCIDENT_RESOLVED" -> "RESOLVED"
        "INCIDENT_CANCELLED" -> "CANCELLED"
        else -> null
    }


    /**
     * Mesh packets can arrive out of order through different Nearby/BLE paths.
     * Never let an older operational reply regress an incident that has already
     * progressed further through the response lifecycle.
     */
    private suspend fun processAnnouncementPacket(packet: BleMeshPacket, now: Long) {
        val tokenHex = packet.transportTokenHex
        val categoryCode = (packet.statusCode shr 4) and 0x0F
        val severityCode = packet.statusCode and 0x0F
        
        val category = when (categoryCode) {
            1 -> "MEDICAL"
            2 -> "ACCIDENT"
            3 -> "FIRE"
            4 -> "DISASTER"
            5 -> "CRIME"
            else -> "GENERAL"
        }
        
        val severity = when (severityCode) {
            0 -> "INFO"
            1 -> "WARNING"
            2 -> "CRITICAL"
            3 -> "EMERGENCY"
            else -> "INFO"
        }

        BleMeshLog.i(
            "PROCESS_ANNOUNCEMENT",
            "token" to BleMeshLog.token(tokenHex),
            "category" to category,
            "severity" to severity,
            "hop" to packet.hopCount
        )

        // Store as a placeholder alert
        if (adminAlertDao.getAlertByUuid(tokenHex) == null) {
            val alert = AdminAlertEntity(
                id = tokenHex.hashCode().toLong(), // Placeholder ID
                uuid = tokenHex,
                authorId = 0,
                authorName = "System Broadcast",
                title = "OFFLINE ALERT: $category",
                body = "A high-priority $severity alert was received via relay network. Connect to the internet to view full details.",
                category = category,
                severity = severity,
                isPinned = severity == "EMERGENCY" || severity == "CRITICAL",
                isActive = true,
                publishedAt = now,
                expiresAt = now + 4 * 3600_000, // 4 hours
                createdAt = now,
                isRead = false,
                isPlaceholder = true
            )
            adminAlertDao.insertAlerts(listOf(alert))
            
            // Trigger high-priority notification with sound
            adminAlertNotifications.showAlert(alert)
        }
    }

    private fun shouldAdvanceIncidentStatus(current: String, next: String): Boolean {
        val currentNormalized = current.uppercase()
        val nextNormalized = next.uppercase()
        if (currentNormalized in TERMINAL_STATUSES) return false
        if (nextNormalized == "CANCELLED") return true

        val rank = mapOf(
            "CREATED" to 0,
            "QUEUED" to 0,
            "RECEIVED" to 1,
            "ACKNOWLEDGED" to 2,
            "DISPATCHED" to 3,
            "EN_ROUTE" to 4,
            "ON_SCENE" to 5,
            "RESOLVED" to 6
        )
        val currentRank = rank[currentNormalized] ?: 0
        val nextRank = rank[nextNormalized] ?: return false
        return nextRank >= currentRank
    }

    private fun statusName(packet: BleMeshPacket): String {
        if (packet.packetType == BleMeshPacketType.ACK) return "ACKNOWLEDGED"
        return when (packet.statusCode) {
            1 -> "ACKNOWLEDGED" // SOS_RECEIVED
            2 -> "EN_ROUTE"     // HELP_EN_ROUTE
            3 -> "DISPATCHED"   // RESCUE_DISPATCHED
            4 -> "EN_ROUTE"     // UNIT_EN_ROUTE
            5 -> "ON_SCENE"     // UNIT_ARRIVING
            6 -> "RESOLVED"     // INCIDENT_RESOLVED
            7 -> "CANCELLED"    // INCIDENT_CANCELLED
            8 -> "DISPATCHED"   // MEDIC_DEPLOYED
            9 -> "EN_ROUTE"     // FIRE_RESPONSE
            else -> "RECEIVED"
        }
    }

    private fun encodeRelayPacket(packet: BleMeshPacket): ByteArray? {
        return when (packet.packetType) {
            BleMeshPacketType.SOS,
            BleMeshPacketType.INCIDENT_REPORT -> BleMeshPacketCodec.encodeEmergencyPacket(
                packetType = packet.packetType,
                emergencyType = packet.emergencyType,
                immediateDanger = packet.immediateDanger,
                subjectRelation = packet.subjectRelation,
                hopCount = packet.hopCount,
                locationSource = packet.locationSource,
                transportToken = packet.transportToken,
                latitude = packet.latitude,
                longitude = packet.longitude,
                horizontalAccuracyMeters = packet.horizontalAccuracyMeters,
                creationTimeSlot = packet.creationTimeSlot,
                originDeviceId = packet.originDeviceId
            )

            BleMeshPacketType.ACK,
            BleMeshPacketType.STATUS -> BleMeshPacketCodec.encodeResponsePacket(
                packetType = packet.packetType,
                hopCount = packet.hopCount,
                transportToken = packet.transportToken,
                statusCode = packet.statusCode,
                creationTimeSlot = packet.creationTimeSlot
            )

            BleMeshPacketType.ANNOUNCEMENT -> {
                val categoryCode = (packet.statusCode shr 4) and 0x0F
                val severityCode = packet.statusCode and 0x0F
                BleMeshPacketCodec.encodeEmergencyPacket(
                    packetType = BleMeshPacketType.ANNOUNCEMENT,
                    emergencyType = "ANNOUNCEMENT",
                    immediateDanger = severityCode > 1,
                    subjectRelation = "SELF",
                    hopCount = packet.hopCount,
                    locationSource = LocationSource.fromCode(severityCode and 0x03),
                    transportToken = packet.transportToken,
                    categoryCode = categoryCode,
                    severityCode = severityCode,
                    creationTimeSlot = packet.creationTimeSlot
                )
            }
        }
    }

    /** True for a position older than one already held, or the retired LOCATION_UPDATE type. */
    private suspend fun isSupersededSos(packet: BleMeshPacket): Boolean =
        packet.emergencyType == "LOCATION_UPDATE" ||
            relayDao.getSeenIdentities(packet.transportTokenHex)
                .mapNotNull(::sosSlotFromIdentity)
                .any { MeshTimeSlot.isNewer(it, than = packet.creationTimeSlot) }

    private fun BleMeshPacket.hasPosition(): Boolean =
        locationSource != LocationSource.UNKNOWN && (latitude != 0.0 || longitude != 0.0)

    /** Room and the servers store an unknown accuracy as 0. */
    private fun BleMeshPacket.storedAccuracy(): Double =
        horizontalAccuracyMeters.takeIf { it < BleMeshPacketCodec.UNKNOWN_ACCURACY }?.toDouble() ?: 0.0

    private fun isExpired(packet: BleMeshPacket): Boolean {
        val maxMinutes = if (
            packet.packetType == BleMeshPacketType.ACK || packet.packetType == BleMeshPacketType.STATUS
        ) 60 else 120
        return MeshTimeSlot.isExpired(packet.creationTimeSlot, maxMinutes, System.currentTimeMillis())
    }



    companion object {
        private val TERMINAL_STATUSES = setOf("RESOLVED", "CANCELLED")
    }
}
