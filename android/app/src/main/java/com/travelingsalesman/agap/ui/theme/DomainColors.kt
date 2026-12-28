package com.travelingsalesman.agap.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CarCrash
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import java.util.Locale

/**
 * Canonical presentation for incident emergency types.
 *
 * Agency classifications deliberately do not belong here: an agency's type
 * (for example, DRRMO or RESCUE) is a separate taxonomy from an incident's
 * emergency type. Only a type that an administrator added takes its icon and
 * color from its agency, see [forAgency].
 */
enum class EmergencyType(
    val label: String,
    val color: Color,
    val icon: ImageVector
) {
    MEDICAL("Medical", BlueMedical, Icons.Outlined.LocalHospital),
    FIRE("Fire", RedPrimary, Icons.Outlined.LocalFireDepartment),
    ACCIDENT("Accident", AmberWarning, Icons.Outlined.CarCrash),
    CRIME("Crime", PurpleCrime, Icons.Outlined.Shield),
    DISASTER("Disaster", PurpleDisaster, Icons.Outlined.Warning);

    companion object {
        /** The standard type with this code, or null for a type that an administrator added. */
        fun standard(code: String?): EmergencyType? {
            val normalized = code?.trim()?.uppercase(Locale.ROOT)
            return entries.firstOrNull { it.name == normalized }
        }

        /** The standard type that an added type looks like. The hosted API lists its SOS under the same one. */
        fun forAgency(agencyType: String?): EmergencyType = when (agencyType) {
            "POLICE" -> CRIME
            "FIRE" -> FIRE
            "MEDICAL" -> MEDICAL
            "DRRMO" -> DISASTER
            else -> ACCIDENT
        }

        /**
         * Resolves both catalog codes and legacy/free-form incident labels to
         * the canonical emergency type used for presentation. An unknown one is
         * an accident, as in the hosted API.
         */
        fun fromCode(code: String?): EmergencyType {
            val normalized = code?.trim()?.uppercase(Locale.ROOT).orEmpty()

            return standard(code)
                ?: when {
                    normalized.contains("MEDICAL") -> MEDICAL
                    normalized.contains("FIRE") -> FIRE
                    normalized.contains("CRIME") ||
                        normalized.contains("POLICE") ||
                        normalized.contains("SECURITY") -> CRIME
                    normalized.contains("ACCIDENT") ||
                        normalized.contains("TRAFFIC") ||
                        normalized.contains("VEHICULAR") -> ACCIDENT
                    normalized.contains("DISASTER") ||
                        normalized.contains("NATURAL") ||
                        normalized.contains("CALAMITY") -> DISASTER
                    else -> ACCIDENT
                }
        }
    }
}

/**
 * Canonical presentation for agency classifications.
 *
 * This intentionally remains separate from [EmergencyType]: an agency may
 * handle several emergency types, and an emergency type may be handled by
 * several agency classifications.
 */
enum class AgencyType(
    val label: String,
    val color: Color
) {
    MEDICAL("Medical", BlueMedical),
    FIRE("Fire", RedPrimary),
    POLICE("Police", BluePolice),
    RESCUE("Rescue", AmberWarning),
    DRRMO("DRRMO", GreenOnline),
    VOLUNTEER("Volunteer", PurpleVolunteer);

    companion object {
        fun fromCode(code: String?): AgencyType? = when (
            code?.trim()?.uppercase(Locale.ROOT)
        ) {
            "MEDICAL", "HEALTH" -> MEDICAL
            "FIRE", "BFP" -> FIRE
            "POLICE", "PNP", "SECURITY" -> POLICE
            "RESCUE" -> RESCUE
            "DRRMO" -> DRRMO
            "VOLUNTEER" -> VOLUNTEER
            else -> null
        }
    }
}
