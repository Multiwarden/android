package com.x8bit.bitwarden.multiwarden

import com.x8bit.bitwarden.data.billing.manager.PremiumStateManager
import com.x8bit.bitwarden.data.billing.model.PremiumCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Multiwarden: "Hide Premium notices". Wraps Bitwarden's [PremiumStateManager] so that, while the
 * setting is on, the vault's "Upgrade to Premium" card, the "Upgraded to Premium" card and the
 * Plan row in Settings are not offered. A "needs attention" card about an existing subscription
 * still shows, and features that need Premium still say so when used. Archive is left out by
 * [MultiwardenArchive].
 */
class MultiwardenPremiumStateManager(
    private val delegate: PremiumStateManager,
    multiwardenSettings: MultiwardenSettings,
    scope: CoroutineScope,
) : PremiumStateManager by delegate {
    private val isHiddenFlow = multiwardenSettings.hidePremiumNoticesFlow

    override val premiumCardStateFlow: StateFlow<PremiumCard> =
        combine(delegate.premiumCardStateFlow, isHiddenFlow, ::hideUpgradeCard)
            .stateIn(
                scope = scope,
                started = SharingStarted.Eagerly,
                initialValue = hideUpgradeCard(
                    card = delegate.premiumCardStateFlow.value,
                    isHidden = isHiddenFlow.value,
                ),
            )

    override val isUpgradedToPremiumCardEligibleFlow: StateFlow<Boolean> =
        delegate.isUpgradedToPremiumCardEligibleFlow.hiddenWhenSet(scope)

    override val isPlanRowEligibleFlow: StateFlow<Boolean> =
        delegate.isPlanRowEligibleFlow.hiddenWhenSet(scope)

    private fun StateFlow<Boolean>.hiddenWhenSet(scope: CoroutineScope): StateFlow<Boolean> =
        combine(this, isHiddenFlow) { isEligible, isHidden -> isEligible && !isHidden }
            .stateIn(
                scope = scope,
                started = SharingStarted.Eagerly,
                initialValue = value && !isHiddenFlow.value,
            )
}

private fun hideUpgradeCard(card: PremiumCard, isHidden: Boolean): PremiumCard =
    if (isHidden && card == PremiumCard.UPGRADE) PremiumCard.NONE else card
