package com.x8bit.bitwarden.data.autofill.provider

import com.bitwarden.policies.PolicyType
import com.bitwarden.vault.CipherListView
import com.bitwarden.vault.CipherListViewType
import com.bitwarden.vault.CipherRepromptType
import com.bitwarden.vault.CipherView
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.autofill.model.AutofillCipher
import com.x8bit.bitwarden.data.platform.manager.PolicyManager
import com.x8bit.bitwarden.data.platform.manager.ciphermatching.CipherMatchingManager
import com.x8bit.bitwarden.data.platform.util.firstWithTimeoutOrNull
import com.x8bit.bitwarden.data.platform.util.identityAutofillAddress
import com.x8bit.bitwarden.data.platform.util.identityAutofillName
import com.x8bit.bitwarden.data.platform.util.isActive
import com.x8bit.bitwarden.data.platform.util.subtitle
import com.x8bit.bitwarden.data.vault.manager.model.GetCipherResult
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.data.vault.repository.model.VaultUnlockData
import com.x8bit.bitwarden.data.vault.repository.util.statusFor
import com.x8bit.bitwarden.multiwarden.MultiAccountVault
import com.x8bit.bitwarden.multiwarden.MultiwardenAutofillAccounts
import com.x8bit.bitwarden.multiwarden.autofillCiphersOfAllAccounts
import timber.log.Timber

/**
 * The duration, in milliseconds, we should wait while waiting for the vault status to not be
 * 'UNLOCKING' before proceeding.
 */
private const val VAULT_LOCKED_TIMEOUT_MS: Long = 500L

/**
 * The duration, in milliseconds, we should wait while retrieving ciphers before proceeding.
 */
private const val GET_CIPHERS_TIMEOUT_MS: Long = 2_000L

/**
 * The default [AutofillCipherProvider] implementation. This service is used for getting current
 * [AutofillCipher]s.
 */
// Multiwarden: the per-account helpers add functions.
@Suppress("TooManyFunctions")
class AutofillCipherProviderImpl(
    private val authRepository: AuthRepository,
    private val cipherMatchingManager: CipherMatchingManager,
    private val vaultRepository: VaultRepository,
    private val policyManager: PolicyManager,
    // Multiwarden: reads the vaults of the other unlocked accounts.
    private val multiAccountVault: MultiAccountVault,
    // Multiwarden: leaves accounts out and puts the last used one first.
    private val multiwardenAutofillAccounts: MultiwardenAutofillAccounts? = null,
) : AutofillCipherProvider {
    private val activeUserId: String? get() = authRepository.activeUserId

    // Multiwarden: autofill works while any account is unlocked, not only the active one.
    override suspend fun isVaultLocked(): Boolean =
        isActiveVaultLocked() &&
            multiAccountVault
                .otherUnlockedAccounts()
                .none { multiwardenAutofillAccounts?.isSuggested(userId = it.userId) != false }

    private suspend fun isActiveVaultLocked(): Boolean {
        val userId = activeUserId ?: return true

        // Wait for any unlocking actions to finish. This can be relevant on startup for Never lock
        // accounts.
        vaultRepository
            .vaultUnlockDataStateFlow
            .firstWithTimeoutOrNull(timeMillis = VAULT_LOCKED_TIMEOUT_MS) {
                it.statusFor(userId = userId) != VaultUnlockData.Status.UNLOCKING
            }

        return !vaultRepository.isVaultUnlocked(userId = userId)
    }

    // Multiwarden: cards of every unlocked account, labelled with their account.
    override suspend fun getCardAutofillCiphers(): List<AutofillCipher.Card> =
        multiAccountVault.autofillCiphersOfAllAccounts(
            activeUserId = activeUserId,
            autofillAccounts = multiwardenAutofillAccounts,
        ) { userId ->
            getCardAutofillCiphers(userId = userId)
        }

    private suspend fun getCardAutofillCiphers(userId: String): List<AutofillCipher.Card> {
        val cipherListViews = getUnlockedCipherListViewsOrNull(userId) ?: return emptyList()
        // Multiwarden: each account's own organization policies.
        val organizationIdsWithCardTypeRestrictions = getActivePolicies(
            userId = userId,
            type = PolicyType.RESTRICTED_ITEM_TYPES,
        )
            .map { it.organizationId }
        return cipherListViews
            .mapNotNull { cipherListView ->
                cipherListView
                    // We only care about non-deleted card ciphers.
                    .takeIf {
                        // Must be card type.
                        it.type is CipherListViewType.Card &&
                            // Must still be active.
                            it.isActive &&
                            // Must not require a reprompt.
                            it.reprompt == CipherRepromptType.NONE &&
                            // Must not be restricted by organization.
                            !it.isExcludedByOrgCardRestrictions(
                                organizationIdsWithCardTypeRestrictions,
                            )
                    }
                    ?.let { nonNullCipherListView ->
                        nonNullCipherListView.id?.let { cipherId ->
                            decryptCipherOrNull(userId, cipherId = cipherId)?.let { cipherView ->
                                AutofillCipher.Card(
                                    cipherId = cipherView.id,
                                    name = cipherView.name,
                                    subtitle = cipherView.subtitle.orEmpty(),
                                    cardholderName = cipherView.card?.cardholderName.orEmpty(),
                                    code = cipherView.card?.code.orEmpty(),
                                    expirationMonth = cipherView.card?.expMonth.orEmpty(),
                                    expirationYear = cipherView.card?.expYear.orEmpty(),
                                    number = cipherView.card?.number.orEmpty(),
                                    brand = cipherView.card?.brand.orEmpty(),
                                )
                            }
                        }
                    }
            }
    }

    // Multiwarden: logins of every unlocked account, labelled with their account.
    override suspend fun getLoginAutofillCiphers(
        uri: String,
    ): List<AutofillCipher.Login> =
        multiAccountVault.autofillCiphersOfAllAccounts(
            activeUserId = activeUserId,
            autofillAccounts = multiwardenAutofillAccounts,
            uri = uri,
        ) { userId ->
            getLoginAutofillCiphers(userId = userId, uri = uri)
        }

    private suspend fun getLoginAutofillCiphers(
        userId: String,
        uri: String,
    ): List<AutofillCipher.Login> {
        val cipherViews = getUnlockedCipherListViewsOrNull(userId) ?: return emptyList()
        // We only care about non-deleted login ciphers.
        val loginCiphers = cipherViews
            .filter {
                // Must be login type
                it.type is CipherListViewType.Login &&
                    // Must still be active.
                    it.isActive &&
                    // Must not require a reprompt.
                    it.reprompt == CipherRepromptType.NONE
            }

        return cipherMatchingManager
            // Filter for ciphers that match the uri in some way.
            .filterCiphersForMatches(
                cipherListViews = loginCiphers,
                matchUri = uri,
            )
            .mapNotNull { cipherListView ->
                cipherListView.id?.let { decryptCipherOrNull(userId, cipherId = it) }
            }
            .map { cipherView ->
                AutofillCipher.Login(
                    cipherId = cipherView.id,
                    isTotpEnabled = cipherView.login?.totp != null,
                    name = cipherView.name,
                    password = cipherView.login?.password.orEmpty(),
                    subtitle = cipherView.subtitle.orEmpty(),
                    username = cipherView.login?.username.orEmpty(),
                    website = uri,
                )
            }
    }

    // Multiwarden: identities of every unlocked account, labelled with their account.
    override suspend fun getIdentityAutofillCiphers(): List<AutofillCipher.Identity> =
        multiAccountVault.autofillCiphersOfAllAccounts(
            activeUserId = activeUserId,
            autofillAccounts = multiwardenAutofillAccounts,
        ) { userId ->
            getIdentityAutofillCiphers(userId = userId)
        }

    private suspend fun getIdentityAutofillCiphers(userId: String): List<AutofillCipher.Identity> {
        val cipherListViews = getUnlockedCipherListViewsOrNull(userId) ?: return emptyList()
        return cipherListViews
            .mapNotNull { cipherListView ->
                cipherListView
                    // We only care about non-deleted identity ciphers.
                    .takeIf {
                        // Must be identity type.
                        it.type is CipherListViewType.Identity &&
                            // Must still be active.
                            it.isActive &&
                            // Must not require a reprompt.
                            it.reprompt == CipherRepromptType.NONE
                    }
                    ?.let { nonNullCipherListView ->
                        nonNullCipherListView.id?.let { cipherId ->
                            decryptCipherOrNull(userId, cipherId = cipherId)?.let { cipherView ->
                                val identityView = cipherView.identity
                                AutofillCipher.Identity(
                                    cipherId = cipherView.id,
                                    name = cipherView.name,
                                    subtitle = cipherView.subtitle.orEmpty(),
                                    fullName = identityView?.identityAutofillName.orEmpty(),
                                    fullAddress = identityView?.identityAutofillAddress.orEmpty(),
                                    title = identityView?.title.orEmpty(),
                                    firstName = identityView?.firstName.orEmpty(),
                                    middleName = identityView?.middleName.orEmpty(),
                                    lastName = identityView?.lastName.orEmpty(),
                                    address1 = identityView?.address1.orEmpty(),
                                    address2 = identityView?.address2.orEmpty(),
                                    address3 = identityView?.address3.orEmpty(),
                                    city = identityView?.city.orEmpty(),
                                    state = identityView?.state.orEmpty(),
                                    postalCode = identityView?.postalCode.orEmpty(),
                                    country = identityView?.country.orEmpty(),
                                    company = identityView?.company.orEmpty(),
                                    email = identityView?.email.orEmpty(),
                                    phone = identityView?.phone.orEmpty(),
                                    ssn = identityView?.ssn.orEmpty(),
                                    passportNumber = identityView?.passportNumber.orEmpty(),
                                    licenseNumber = identityView?.licenseNumber.orEmpty(),
                                )
                            }
                        }
                    }
            }
    }

    /**
     * Get available [CipherView]s if possible.
     */
    private suspend fun getUnlockedCipherListViewsOrNull(userId: String): List<CipherListView>? {
        // Multiwarden: other accounts' ciphers come from their own vault.
        if (userId != activeUserId) return multiAccountVault.getCipherListViews(userId = userId)
        return vaultRepository
            .decryptCipherListResultStateFlow
            .takeUnless { isActiveVaultLocked() }
            ?.firstWithTimeoutOrNull(timeMillis = GET_CIPHERS_TIMEOUT_MS) { it.data != null }
            ?.data
            ?.successes
    }

    private suspend fun decryptCipherOrNull(userId: String, cipherId: String): CipherView? =
        // Multiwarden: other accounts' ciphers are decrypted with their own keys.
        when (
            val result = if (userId == activeUserId) {
                vaultRepository.getCipher(cipherId = cipherId)
            } else {
                multiAccountVault.getCipher(userId = userId, cipherId = cipherId)
            }
        ) {
            GetCipherResult.CipherNotFound -> {
                Timber.e("Cipher not found for autofill.")
                null
            }

            is GetCipherResult.Failure -> {
                Timber.e(result.error, "Failed to decrypt cipher for autofill.")
                null
            }

            is GetCipherResult.Success -> result.cipherView
        }

    // Multiwarden: the active account keeps using the active policies.
    private fun getActivePolicies(userId: String, type: PolicyType) =
        if (userId == activeUserId) {
            policyManager.getActivePolicies(type = type)
        } else {
            policyManager.getUserPolicies(userId = userId, type = type)
        }

    /**
     * Checks if this [CipherListView] item should be excluded from autofill due to
     * organization-based card type restrictions.
     *
     * It's considered restricted if:
     * 1. There are organizations with card type restrictions AND this item is a personal vault item
     * (organizationId is null).
     * 2. OR this item belongs to an organization that has card type restrictions.
     */
    private fun CipherListView.isExcludedByOrgCardRestrictions(
        restrictingOrgIds: List<String>,
    ): Boolean {
        if (restrictingOrgIds.isEmpty()) {
            return false
        }
        // If personal vault (no orgId), restricted if any org has restrictions.
        return organizationId == null ||
            // If part of an org, restricted if that org is in the restricting list.
            organizationId in restrictingOrgIds
    }
}
