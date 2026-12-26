package com.x8bit.bitwarden.multiwarden

import android.os.Parcelable
import androidx.annotation.StringRes
import com.bitwarden.vault.CipherListView
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.data.vault.repository.util.sortAlphabetically
import kotlinx.parcelize.Parcelize

/**
 * Multiwarden: the orders the vault's items can be listed in. Bitwarden only lists them by name.
 *
 * @property labelRes How the sort menu names the order.
 */
enum class MultiwardenItemSort(@get:StringRes val labelRes: Int) {
    NAME(labelRes = R.string.multiwarden_sort_name),
    MODIFIED(labelRes = R.string.multiwarden_sort_modified),
    CREATED(labelRes = R.string.multiwarden_sort_created),
    LAST_USED(labelRes = R.string.multiwarden_sort_last_used),
}

/**
 * Multiwarden: what the vault screens add to Bitwarden's lists.
 *
 * @property itemSort The order of the items.
 * @property areShortcutsShown Whether the folder shortcuts and the sort button are shown.
 */
@Parcelize
data class MultiwardenListOptions(
    val itemSort: MultiwardenItemSort = MultiwardenItemSort.NAME,
    val areShortcutsShown: Boolean = false,
) : Parcelable

/**
 * Sorts the items by [itemSort]: the date orders newest first, and items with the same date (or
 * that were never used) by name.
 *
 * @param usedAt When items were last used, by their ID.
 */
fun List<CipherListView>.sortedInOrder(
    itemSort: MultiwardenItemSort,
    usedAt: Map<String, Long>,
): List<CipherListView> {
    val byName = sortAlphabetically()
    return when (itemSort) {
        MultiwardenItemSort.NAME -> byName
        MultiwardenItemSort.MODIFIED -> byName.sortedByDescending { it.revisionDate }
        MultiwardenItemSort.CREATED -> byName.sortedByDescending { it.creationDate }
        MultiwardenItemSort.LAST_USED -> byName.sortedByDescending { usedAt[it.id] ?: 0L }
    }
}
