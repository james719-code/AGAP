package com.travelingsalesman.agap.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.travelingsalesman.agap.ui.theme.AgapButtonColors
import com.travelingsalesman.agap.ui.theme.AgapSpacing

/** Every type on a row of its own, for when there are more than the SOS dial has places. */
@Composable
internal fun EmergencyTypeList(
    types: List<EmergencyTypeOption>,
    selectedCode: String,
    onChosen: (EmergencyTypeOption) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(AgapSpacing.sm)
    ) {
        types.forEach { option ->
            val active = option.code.equals(selectedCode, ignoreCase = true)
            TypeLabel(
                icon = option.icon,
                label = option.label,
                active = active,
                iconTint = if (active) MaterialTheme.colorScheme.onSurface else option.iconTintColor(),
                modifier = Modifier.fillMaxWidth().selectable(active, role = Role.RadioButton) { onChosen(option) }
            )
        }
    }
}

/** Opened by More on Home. Picking a type here only puts it on the dial. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AllEmergencyTypesSheet(
    types: List<EmergencyTypeOption>,
    selectedCode: String,
    onPicked: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = AgapSpacing.xl, end = AgapSpacing.xl, bottom = AgapSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(AgapSpacing.lg)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AgapSpacing.xs)) {
                Text(
                    "All emergency types",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "Pick one to put it on the dial. Nothing is sent yet.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            EmergencyTypeList(types, selectedCode, onChosen = { onPicked(it.code) })
        }
    }
}

/** Picking a type sends nothing, so this says what does. It also leads back to the list, because More is gone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PickedTypeHint(picked: EmergencyTypeOption, onShowAll: () -> Unit) {
    // Beside each other, because on a small phone the raised SOS button covers the middle of the next line.
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AgapSpacing.sm)) {
        Text(
            "Drag the red button to ${picked.displayName}.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).widthIn(min = 200.dp).align(Alignment.CenterVertically)
        )
        TextButton(onClick = onShowAll, colors = AgapButtonColors.text) { Text("All types") }
    }
}
