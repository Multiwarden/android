package com.x8bit.bitwarden.multiwarden.ui.settings

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import com.bitwarden.annotation.OmitFromCoverage
import com.bitwarden.ui.platform.base.util.composableWithPushTransitions
import kotlinx.serialization.Serializable

/**
 * Multiwarden: the type-safe route for Settings → Multiwarden.
 */
@OmitFromCoverage
@Serializable
data object MultiwardenSettingsRoute

/**
 * Multiwarden: adds Settings → Multiwarden to the nav graph.
 */
fun NavGraphBuilder.multiwardenSettingsDestination(
    onNavigateBack: () -> Unit,
) {
    composableWithPushTransitions<MultiwardenSettingsRoute> {
        MultiwardenSettingsScreen(onNavigateBack = onNavigateBack)
    }
}

/**
 * Multiwarden: navigates to Settings → Multiwarden.
 */
fun NavController.navigateToMultiwardenSettings(navOptions: NavOptions? = null) {
    navigate(route = MultiwardenSettingsRoute, navOptions = navOptions)
}
