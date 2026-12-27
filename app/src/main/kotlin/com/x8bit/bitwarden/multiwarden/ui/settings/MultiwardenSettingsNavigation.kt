package com.x8bit.bitwarden.multiwarden.ui.settings

import androidx.navigation3.runtime.EntryProviderScope
import com.bitwarden.ui.platform.navigation.NavigationController
import com.bitwarden.ui.platform.navigation.util.pushEntry
import com.x8bit.bitwarden.multiwarden.ui.health.MultiwardenHealthScreen
import com.x8bit.bitwarden.ui.platform.feature.settings.SettingsGraph
import com.x8bit.bitwarden.ui.vault.model.VaultItemCipherType

/**
 * Multiwarden: adds Settings → Multiwarden and Settings → Health to the settings navigation
 * entries. Their routes, [SettingsGraph.MultiwardenRoute] and
 * [SettingsGraph.MultiwardenHealthRoute], live in [SettingsGraph] because that class is sealed.
 */
fun EntryProviderScope<SettingsGraph>.multiwardenSettingsDestination(
    onNavigateBack: () -> Unit,
    onNavigateToItem: (itemId: String, cipherType: VaultItemCipherType) -> Unit,
) {
    pushEntry<SettingsGraph.MultiwardenRoute> {
        MultiwardenSettingsScreen(
            onNavigateBack = onNavigateBack,
        )
    }
    pushEntry<SettingsGraph.MultiwardenHealthRoute> {
        MultiwardenHealthScreen(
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
 * Multiwarden: navigates to Settings → Health.
 */
fun NavigationController<SettingsGraph>.navigateToMultiwardenHealth() {
    this.navigate(route = SettingsGraph.MultiwardenHealthRoute)
}
