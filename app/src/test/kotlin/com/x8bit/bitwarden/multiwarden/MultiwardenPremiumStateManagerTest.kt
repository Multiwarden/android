package com.x8bit.bitwarden.multiwarden

import com.x8bit.bitwarden.data.billing.manager.PremiumStateManager
import com.x8bit.bitwarden.data.billing.model.PremiumCard
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiwardenPremiumStateManagerTest {
    private val mutablePremiumCardFlow = MutableStateFlow(PremiumCard.UPGRADE)
    private val mutableUpgradedCardEligibleFlow = MutableStateFlow(true)
    private val mutablePlanRowEligibleFlow = MutableStateFlow(true)
    private val delegate: PremiumStateManager = mockk {
        every { premiumCardStateFlow } returns mutablePremiumCardFlow
        every { isUpgradedToPremiumCardEligibleFlow } returns mutableUpgradedCardEligibleFlow
        every { isPlanRowEligibleFlow } returns mutablePlanRowEligibleFlow
        every { dismissPremiumUpgradeBanner() } just runs
    }
    private val mutableHidePremiumNoticesFlow = MutableStateFlow(false)
    private val mutableRememberSaveAccountFlow = MutableStateFlow(true)
    private val mutableListOptionsFlow =
        MutableStateFlow(MultiwardenListOptions(areShortcutsShown = true))
    private val settings = object : MultiwardenSettings {
        override val hidePremiumNoticesFlow: StateFlow<Boolean> = mutableHidePremiumNoticesFlow
        override fun setHidePremiumNotices(isHidden: Boolean) {
            mutableHidePremiumNoticesFlow.value = isHidden
        }

        override val rememberSaveAccountFlow: StateFlow<Boolean> = mutableRememberSaveAccountFlow
        override fun setRememberSaveAccount(isRemembered: Boolean) {
            mutableRememberSaveAccountFlow.value = isRemembered
        }

        override val listOptionsFlow: StateFlow<MultiwardenListOptions> = mutableListOptionsFlow
        override fun setListOptions(listOptions: MultiwardenListOptions) {
            mutableListOptionsFlow.value = listOptions
        }
    }

    private fun createManager(): PremiumStateManager = MultiwardenPremiumStateManager(
        delegate = delegate,
        multiwardenSettings = settings,
        scope = CoroutineScope(Dispatchers.Unconfined),
    )

    @Test
    fun `notices should pass through while the setting is off`() {
        val manager = createManager()
        assertEquals(PremiumCard.UPGRADE, manager.premiumCardStateFlow.value)
        assertTrue(manager.isUpgradedToPremiumCardEligibleFlow.value)
        assertTrue(manager.isPlanRowEligibleFlow.value)
    }

    @Test
    fun `upgrade card, upgraded card and plan row should be hidden while the setting is on`() {
        val manager = createManager()

        settings.setHidePremiumNotices(isHidden = true)

        assertEquals(PremiumCard.NONE, manager.premiumCardStateFlow.value)
        assertFalse(manager.isUpgradedToPremiumCardEligibleFlow.value)
        assertFalse(manager.isPlanRowEligibleFlow.value)

        settings.setHidePremiumNotices(isHidden = false)

        assertEquals(PremiumCard.UPGRADE, manager.premiumCardStateFlow.value)
        assertTrue(manager.isPlanRowEligibleFlow.value)
    }

    @Test
    fun `needs attention card should still show while the setting is on`() {
        mutableHidePremiumNoticesFlow.value = true
        mutablePremiumCardFlow.value = PremiumCard.NEEDS_ATTENTION

        val manager = createManager()

        assertEquals(PremiumCard.NEEDS_ATTENTION, manager.premiumCardStateFlow.value)
    }

    @Test
    fun `other calls should go to Bitwarden's manager`() {
        createManager().dismissPremiumUpgradeBanner()
        verify { delegate.dismissPremiumUpgradeBanner() }
    }
}
