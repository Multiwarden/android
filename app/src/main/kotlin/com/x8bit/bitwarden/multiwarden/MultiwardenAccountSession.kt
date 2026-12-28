package com.x8bit.bitwarden.multiwarden

import com.x8bit.bitwarden.data.auth.repository.model.UserState
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Multiwarden: remembers which account the user is working in while an item, or a new item, of
 * another account is open and that account is temporarily the active one (see
 * [MultiwardenActiveAccount]).
 *
 * It has no dependencies, so Bitwarden's lowest-level classes can ask it. Bitwarden starts the UI
 * over and checks the vault timeout whenever the active account changes. That is right when the
 * user switches accounts, but not when Multiwarden does it for them.
 */
@Singleton
class MultiwardenAccountSession @Inject constructor() {
    /**
     * Whether the combined vault is switched on (see [MultiwardenCombinedVault]): "Lock" is about
     * every account then.
     */
    @Volatile
    var isCombinedModeOn: Boolean = false

    /** The account each open screen works in, oldest screen first. */
    private val holders = LinkedHashMap<Any, String>()

    /**
     * The account to return to once every screen that uses another account is closed, or `null`
     * when no screen does.
     */
    @get:Synchronized
    var homeUserId: String? = null
        private set

    /**
     * The account that the most recently opened screen works in, or `null` when there is none.
     */
    @get:Synchronized
    val heldUserId: String?
        get() = holders.values.lastOrNull()

    /**
     * Records that [holder] works in the account with the given [userId], while the account with
     * the given [activeUserId] is active.
     */
    @Synchronized
    fun hold(holder: Any, userId: String, activeUserId: String) {
        if (homeUserId == null) homeUserId = activeUserId
        holders.remove(holder)
        holders[holder] = userId
    }

    /**
     * Forgets [holder]. Returns whether it was known.
     */
    @Synchronized
    fun release(holder: Any): Boolean = holders.remove(holder) != null

    /**
     * Forgets every screen and the account to return to.
     */
    @Synchronized
    fun clear() {
        holders.clear()
        homeUserId = null
    }

    /**
     * The [userState] as the navigation should see it: with the account the user is working in as
     * the active one, also while another account is temporarily active. When that other account
     * gets locked, its screens can't go on, so the navigation is told about it.
     */
    @Synchronized
    fun visibleUserState(userState: UserState?): UserState? {
        val home = homeUserId ?: return userState
        if (userState == null || userState.activeUserId != heldUserId) return userState
        if (!userState.activeAccount.isVaultUnlocked) return userState
        if (userState.accounts.none { it.userId == home }) return userState
        return userState.copy(activeUserId = home)
    }

    /**
     * Whether the change of the active account from [previousUserId] to [currentUserId] only
     * opens an item of another account, so the user has not left [previousUserId].
     */
    @Synchronized
    fun isStillInUse(previousUserId: String, currentUserId: String): Boolean =
        previousUserId == homeUserId && currentUserId == heldUserId

    /**
     * Every account the user is working in, given the [activeUserId]: when the app goes to the
     * background, the vault timeout of each of them starts.
     */
    @Synchronized
    fun userIdsInUse(activeUserId: String): Set<String> = setOfNotNull(activeUserId, homeUserId)
}
