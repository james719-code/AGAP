package com.travelingsalesman.agap.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import java.util.Locale

/**
 * Lets text grow with the phone's text size setting, but only up to [max] times. For places with a
 * fixed size, such as a badge or a navigation label, where larger text would be cut off.
 */
@Composable
internal fun LimitTextSize(max: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val limited = if (density.fontScale <= max) density else Density(density.density, max)
    CompositionLocalProvider(LocalDensity provides limited, content = content)
}

/** A code from the server as people read it: "EN_ROUTE" becomes "En route". */
internal fun readableCode(code: String): String =
    code.replace('_', ' ').lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }

/** "1 unit", "2 units". */
internal fun countOf(count: Int, one: String, many: String = one + "s"): String =
    "$count ${if (count == 1) one else many}"
