package com.x8bit.bitwarden.data.autofill.manager

import android.app.Activity
import android.content.Intent
import com.bitwarden.core.data.manager.dispatcher.DispatcherManager
import com.bitwarden.vault.CipherView
import com.x8bit.bitwarden.data.autofill.builder.FilledDataBuilder
import com.x8bit.bitwarden.data.autofill.builder.FilledDataBuilderImpl
import com.x8bit.bitwarden.data.autofill.model.AutofillRequest
import com.x8bit.bitwarden.data.autofill.parser.AutofillParser
import com.x8bit.bitwarden.data.autofill.util.buildDataset
import com.x8bit.bitwarden.data.autofill.util.createAutofillSelectionResultIntent
import com.x8bit.bitwarden.data.autofill.util.getAutofillAssistStructureOrNull
import com.x8bit.bitwarden.data.autofill.util.toAutofillAppInfo
import com.x8bit.bitwarden.data.autofill.util.toAutofillCipherProvider
import com.x8bit.bitwarden.data.platform.manager.event.OrganizationEventManager
import com.x8bit.bitwarden.data.platform.manager.model.OrganizationEvent
import com.x8bit.bitwarden.multiwarden.MultiAccountVault
import com.x8bit.bitwarden.multiwarden.MultiwardenAutofillAccounts
import com.x8bit.bitwarden.multiwarden.MultiwardenLastUsed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Primary implementation of [AutofillCompletionManager].
 */
@Suppress("LongParameterList")
class AutofillCompletionManagerImpl(
    private val autofillParser: AutofillParser,
    dispatcherManager: DispatcherManager,
    private val filledDataBuilderProvider: (CipherView) -> FilledDataBuilder =
        { createSingleItemFilledDataBuilder(cipherView = it) },
    private val organizationEventManager: OrganizationEventManager,
    private val totpManager: AutofillTotpManager,
    // Multiwarden: items can come from any unlocked account.
    private val multiAccountVault: MultiAccountVault,
    private val multiwardenLastUsed: MultiwardenLastUsed? = null,
    private val multiwardenAutofillAccounts: MultiwardenAutofillAccounts? = null,
) : AutofillCompletionManager {
    private val mainScope = CoroutineScope(dispatcherManager.main)

    override fun completeAutofill(
        activity: Activity,
        cipherView: CipherView,
    ) {
        val autofillAppInfo = activity.toAutofillAppInfo()
        val assistStructure = activity
            .intent
            ?.getAutofillAssistStructureOrNull()
            ?: run {
                Timber.w("Assist structure not found")
                activity.cancelAndFinish()
                return
            }

        val autofillRequest = autofillParser
            .parse(
                autofillAppInfo = autofillAppInfo,
                assistStructure = assistStructure,
            )
        if (autofillRequest !is AutofillRequest.Fillable) {
            Timber.w("Request is not fillable")
            activity.cancelAndFinish()
            return
        }

        val fillDataBuilder = filledDataBuilderProvider(cipherView)
        // We'll launch a coroutine here but this code will technically run synchronously given
        // how we've constructed a single-item AutofillCipherProvider.
        mainScope.launch {
            val dataset = fillDataBuilder
                .build(autofillRequest)
                .filledPartitions
                .firstOrNull()
                ?.buildDataset(
                    autofillAppInfo = autofillAppInfo,
                    authIntentSender = null,
                )
                ?: run {
                    Timber.w("Dataset not found")
                    activity.cancelAndFinish()
                    return@launch
                }
            totpManager.tryCopyTotpToClipboard(cipherView = cipherView)
            val resultIntent = createAutofillSelectionResultIntent(dataset)
            Timber.d("Autofill success")
            activity.setResultAndFinish(resultIntent = resultIntent)
            // Multiwarden: the next suggestions here start with the account of this item.
            multiwardenAutofillAccounts?.rememberFill(
                uri = autofillRequest.uri,
                userId = cipherView.id
                    ?.let { multiAccountVault.findOtherOwner(cipherId = it) }
                    ?.userId,
            )
            cipherView.id
                // Multiwarden: for the "Recently used" order, whichever account the item is in.
                ?.also { multiwardenLastUsed?.markUsed(cipherId = it) }
                // Multiwarden: organization events are only recorded for the active account.
                ?.takeIf { multiAccountVault.findOtherOwner(cipherId = it) == null }
                ?.let {
                    organizationEventManager.trackEvent(
                        event = OrganizationEvent.CipherClientAutoFilled(cipherId = it),
                    )
                }
        }
    }
}

private fun createSingleItemFilledDataBuilder(
    cipherView: CipherView,
): FilledDataBuilder =
    FilledDataBuilderImpl(
        autofillCipherProvider = cipherView.toAutofillCipherProvider(),
    )

private fun Activity.cancelAndFinish() {
    this.setResult(Activity.RESULT_CANCELED)
    this.finish()
}

private fun Activity.setResultAndFinish(resultIntent: Intent) {
    this.setResult(Activity.RESULT_OK, resultIntent)
    this.finish()
}
