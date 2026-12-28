package com.travelingsalesman.agap.ui.components

import android.content.pm.ActivityInfo
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalConfiguration

/**
 * For a page with the SOS dial. A phone held sideways is not tall enough to show the dial, so the
 * page stays upright there. Tablets have the room and can turn.
 */
@Composable
internal fun KeepUprightOnPhones() {
    val activity = LocalActivity.current
    val isPhone = LocalConfiguration.current.smallestScreenWidthDp < 600
    DisposableEffect(activity, isPhone) {
        if (isPhone) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose {
            // Not while the screen is turning: the same page comes right back, and the screen would turn again.
            if (isPhone && activity?.isChangingConfigurations == false) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}
