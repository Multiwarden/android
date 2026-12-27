package com.x8bit.bitwarden.multiwarden

import com.x8bit.bitwarden.data.auth.repository.AuthRepository

/**
 * Multiwarden: which accounts autofill suggests items from, and in what order.
 */
class MultiwardenAutofillAccounts(
    private val authRepository: AuthRepository,
    private val settings: MultiwardenSettings,
    private val saveAccounts: MultiwardenSaveAccounts,
) {
    /**
     * Whether items of the account with the given [userId] are suggested. They are, unless the
     * user left the account out.
     */
    fun isSuggested(userId: String): Boolean =
        settings.accountOptionsFlow.value[userId]?.isSuggested != false

    /**
     * The given accounts without the ones that are left out, and with the one last used for the
     * website or app at [uri] first.
     */
    fun inOrder(userIds: List<String>, uri: String?): List<String> {
        val preferredUserId = uri
            ?.takeIf { settings.preferLastUsedAccountFlow.value }
            ?.let { saveAccounts.lastAccountFor(uri = it) }
        return userIds
            .filter { isSuggested(userId = it) }
            .sortedByDescending { it == preferredUserId }
    }

    /**
     * Remembers that an item of the account with the given [userId] was filled in at [uri].
     */
    fun rememberFill(uri: String?, userId: String?) {
        saveAccounts.rememberUri(
            uri = uri ?: return,
            userId = userId ?: authRepository.activeUserId ?: return,
            knownUserIds = authRepository
                .userStateFlow
                .value
                ?.accounts
                .orEmpty()
                .map { it.userId }
                .toSet(),
        )
    }
}
