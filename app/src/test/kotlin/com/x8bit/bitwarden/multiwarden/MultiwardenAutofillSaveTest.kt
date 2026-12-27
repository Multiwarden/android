package com.x8bit.bitwarden.multiwarden

import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import com.bitwarden.core.data.manager.dispatcher.FakeDispatcherManager
import com.bitwarden.policies.PolicyType
import com.x8bit.bitwarden.data.autofill.processor.AutofillProcessorImpl
import com.x8bit.bitwarden.data.platform.manager.PolicyManager
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import org.junit.jupiter.api.Test

/**
 * Tests when Bitwarden's autofill offers to save a login while the active account may only save in
 * its organization.
 */
class MultiwardenAutofillSaveTest {
    private val policyManager: PolicyManager = mockk {
        every { getActivePolicies(type = any()) } returns listOf(mockk())
    }
    private val saveCallback: SaveCallback = mockk { every { onSuccess() } just runs }
    private val saveRequest: SaveRequest = mockk {
        every { fillContexts } returns emptyList()
    }

    @Test
    fun `saving should go on when another account allows it`() {
        setOtherAccountRestricted(isRestricted = false)

        processSaveRequest()

        verify { saveRequest.fillContexts }
    }

    @Test
    fun `saving should not be offered when no account allows it`() {
        setOtherAccountRestricted(isRestricted = true)

        processSaveRequest()

        verify(exactly = 0) { saveRequest.fillContexts }
        verify { saveCallback.onSuccess() }
    }

    private fun setOtherAccountRestricted(isRestricted: Boolean) {
        every {
            policyManager.getUserPolicies(
                userId = "other",
                type = PolicyType.ORGANIZATION_DATA_OWNERSHIP,
            )
        } returns if (isRestricted) listOf(mockk()) else emptyList()
    }

    private fun processSaveRequest() {
        AutofillProcessorImpl(
            dispatcherManager = FakeDispatcherManager(),
            filledDataBuilder = mockk(),
            fillResponseBuilder = mockk(),
            parser = mockk(),
            policyManager = policyManager,
            saveInfoBuilder = mockk(),
            settingsRepository = mockk { every { isAutofillSavePromptDisabled } returns false },
            multiAccountVault = mockk {
                every { otherUnlockedAccounts() } returns listOf(
                    MultiwardenAccount(userId = "other", email = "", isPremium = false),
                )
            },
        ).processSaveRequest(
            autofillAppInfo = mockk(),
            request = saveRequest,
            saveCallback = saveCallback,
        )
    }
}
