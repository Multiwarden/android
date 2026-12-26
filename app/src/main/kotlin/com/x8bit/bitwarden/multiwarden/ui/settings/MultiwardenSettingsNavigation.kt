package com.x8bit.bitwarden.multiwarden.ui.settings

import androidx.navigation3.runtime.EntryProviderScope
import com.bitwarden.ui.platform.navigation.NavigationController
import com.bitwarden.ui.platform.navigation.util.pushEntry
import com.x8bit.bitwarden.multiwarden.ui.tidy.MultiwardenTidyScreen
import com.x8bit.bitwarden.ui.platform.feature.settings.SettingsGraph
import com.x8bit.bitwarden.ui.vault.model.VaultItemCipherType

/**
 * Multiwarden: adds Settings → Multiwarden and its Tidy up vault to the settings navigation
 * entries. Their routes, [SettingsGraph.MultiwardenRoute] and [SettingsGraph.MultiwardenTidyRoute],
 * live in [SettingsGraph] because that class is sealed.
 */
fun EntryProviderScope<SettingsGraph>.multiwardenSettingsDestination(
    onNavigateBack: () -> Unit,
    onNavigateToTidy: () -> Unit,
    onNavigateToItem: (itemId: String, cipherType: VaultItemCipherType) -> Unit,
) {
    pushEntry<SettingsGraph.MultiwardenRoute> {
        MultiwardenSettingsScreen(
            onNavigateBack = onNavigateBack,
            onNavigateToTidy = onNavigateToTidy,
        )
    }
    pushEntry<SettingsGraph.MultiwardenTidyRoute> {
        MultiwardenTidyScreen(
            onNavigateBack = onNavigateBack,
            onNavigateToItem = onNavigateToItem,
        )
    }
}

/**
 * Multiwarden: navigates to Settings → Multiwarden.
 */
fun NavigationController<SettingsGraph>.navigateToMultiwardenSettings() {
    this.navigate(route = SettingsGraph.MultiwardenRoute)
}

/**
 * Multiwarden: navigates to Tidy up vault.
 */
fun NavigationController<SettingsGraph>.navigateToMultiwardenTidy() {
    this.navigate(route = SettingsGraph.MultiwardenTidyRoute)
}
