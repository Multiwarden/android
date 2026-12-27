package com.x8bit.bitwarden.multiwarden

import com.x8bit.bitwarden.data.auth.repository.model.UserState
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The longest name an account can have.
 */
const val MULTIWARDEN_MAX_ACCOUNT_NAME_LENGTH: Int = 40

/**
 * Multiwarden: what the user chose for one account. Stored on this device only, and kept when the
 * account logs out.
 *
 * @property name The user's own name for the account, or `null` to show its email address.
 * @property isSuggested Whether the account's items are suggested by autofill.
 */
@Serializable
data class MultiwardenAccountOptions(
    @SerialName("name")
    val name: String? = null,
    @SerialName("autofill")
    val isSuggested: Boolean = true,
) {
    /**
     * These options with a name that can be shown: trimmed, not too long and not empty.
     */
    fun normalized(): MultiwardenAccountOptions = copy(
        name = name
            ?.trim()
            ?.take(n = MULTIWARDEN_MAX_ACCOUNT_NAME_LENGTH)
            ?.trim()
            ?.ifEmpty { null },
    )
}

/**
 * Multiwarden: adds the user's own name for each account.
 */
fun UserState.withMultiwardenNames(
    accountOptions: Map<String, MultiwardenAccountOptions>,
): UserState = copy(
    accounts = accounts.map { it.copy(multiwardenName = accountOptions[it.userId]?.name) },
)

/**
 * Multiwarden: how a list that also has the other [accounts] names this account: its own name or
 * its email address, with something to tell it apart when another one is called the same.
 */
fun UserState.Account.multiwardenLabelAmong(accounts: List<UserState.Account>): String {
    val label = multiwardenLabel
    return when {
        accounts.count { it.multiwardenLabel == label } < 2 -> label
        multiwardenName != null -> "$label ($email)"
        else -> "$label (${environment.label})"
    }
}
