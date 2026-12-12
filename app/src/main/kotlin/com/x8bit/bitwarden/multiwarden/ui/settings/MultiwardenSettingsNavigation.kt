package com.x8bit.bitwarden.multiwarden.ui.settings

import androidx.navigation3.runtime.EntryProviderScope
import com.bitwarden.ui.platform.navigation.NavigationController
import com.bitwarden.ui.platform.navigation.util.pushEntry
import com.x8bit.bitwarden.ui.platform.feature.settings.SettingsGraph

/**
 * Multiwarden: adds Settings → Multiwarden to the settings navigation entries. Its route,
 * [SettingsGraph.MultiwardenRoute], lives in [SettingsGraph] because that class is sealed.
 */
fun EntryProviderScope<SettingsGraph>.multiwardenSettingsDestination(
    onNavigateBack: () -> Unit,
) {
    pushEntry<SettingsGraph.MultiwardenRoute> {
        MultiwardenSettingsScreen(onNavigateBack = onNavigateBack)
    }
}

/**
 * Multiwarden: navigates to Settings → Multiwarden.
 */
fun NavigationController<SettingsGraph>.navigateToMultiwardenSettings() {
    this.navigate(route = SettingsGraph.MultiwardenRoute)
}
