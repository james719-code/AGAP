package com.travelingsalesman.agap.ui.screens.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.travelingsalesman.agap.ui.components.LimitTextSize
import com.travelingsalesman.agap.ui.map.MapLegendEntry
import com.travelingsalesman.agap.ui.map.MapPins
import com.travelingsalesman.agap.ui.theme.AgapShape
import com.travelingsalesman.agap.ui.theme.AgapSpacing
import com.travelingsalesman.agap.ui.theme.AgapStatus
import com.travelingsalesman.agap.ui.theme.BlueMedical
import com.travelingsalesman.agap.ui.theme.contentColorForAccent

@Composable
internal fun LiveMapLegendV2(
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.width(170.dp),
        shape = AgapShape.lg,
        color = MapPanelStrong,
        border = BorderStroke(
            1.dp,
            MapBorder
        ),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(AgapSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AgapSpacing.sm)
        ) {
            Text(
                text = "MAP LEGEND",
                color = MapText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            )

            MapPins.legend.forEach { LegendRowV2(it) }
        }
    }
}

@Composable
internal fun LegendRowV2(entry: MapLegendEntry) {
    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Looks like the pin, letters included, so colors alone never have to tell them apart.
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(entry.color)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center
        ) {
            LimitTextSize(1f) {
                Text(
                    text = entry.letters,
                    color = contentColorForAccent(entry.color),
                    fontSize = 11.sp,
                    lineHeight = 11.sp,
                    letterSpacing = (-0.5).sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.width(AgapSpacing.sm))

        Text(
            text = entry.label,
            color = MapTextMuted,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
internal fun LiveMapFilterPanelV2(
    showIncidents: Boolean,
    showResponders: Boolean,
    onlyOpen: Boolean,
    onShowIncidentsChange: (Boolean) -> Unit,
    onShowRespondersChange: (Boolean) -> Unit,
    onOnlyOpenChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.width(250.dp),
        shape = AgapShape.xl,
        color = MapPanelStrong,
        border = BorderStroke(
            1.dp,
            MapBorder
        ),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(AgapSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AgapSpacing.md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "MAP FILTERS",
                        color = MapText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp
                    )

                    Text(
                        text = "Visible operational layers",
                        color = MapTextMuted,
                        fontSize = 11.sp
                    )
                }

                TextButton(
                    onClick = onClose
                ) {
                    Text(
                        text = "DONE",
                        color = AgapStatus.info,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            FilterRowV2(
                title = "Incidents",
                subtitle = "Emergency markers",
                checked = showIncidents,
                onCheckedChange = onShowIncidentsChange
            )

            FilterRowV2(
                title = "Responder units",
                subtitle = "Field resources",
                checked = showResponders,
                onCheckedChange = onShowRespondersChange
            )

            FilterRowV2(
                title = "Open incidents only",
                subtitle = "Hide resolved calls",
                checked = onlyOpen,
                onCheckedChange = onOnlyOpenChange
            )
        }
    }
}

@Composable
internal fun FilterRowV2(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                color = MapText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = subtitle,
                color = MapTextMuted,
                fontSize = 11.sp
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = BlueMedical,
                uncheckedThumbColor = MapTextMuted,
                uncheckedTrackColor = MapPanelSoft,
                uncheckedBorderColor = MapBorder
            )
        )
    }
}
