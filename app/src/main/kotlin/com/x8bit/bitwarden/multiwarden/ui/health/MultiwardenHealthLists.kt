package com.x8bit.bitwarden.multiwarden.ui.health

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bitwarden.ui.platform.base.util.standardHorizontalMargin
import com.bitwarden.ui.platform.base.util.toListItemCardStyle
import com.bitwarden.ui.platform.components.button.BitwardenOutlinedButton
import com.bitwarden.ui.platform.components.header.BitwardenListHeaderText
import com.bitwarden.ui.platform.components.indicator.BitwardenCircularProgressIndicator
import com.bitwarden.ui.platform.components.model.CardStyle
import com.bitwarden.ui.platform.resource.BitwardenDrawable
import com.bitwarden.ui.platform.resource.BitwardenString
import com.bitwarden.ui.platform.theme.BitwardenTheme
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.multiwarden.PasswordRisk

/**
 * The overview: how many passwords need fixing, and the lists with a count each.
 */
internal fun LazyListScope.overviewItems(
    state: MultiwardenHealthState,
    onAction: (MultiwardenHealthAction) -> Unit,
) {
    item(key = "summary") {
        Summary(state = state, onAction = onAction)
    }
    val passwords = state.passwords as? MultiwardenHealthState.Passwords.Ready
    if (passwords != null) {
        itemsIndexed(
            items = PasswordRisk.entries,
            key = { _, risk -> "risk_$risk" },
        ) { index, risk ->
            MultiwardenHealthRow(
                text = stringResource(id = risk.titleRes),
                count = passwords.atRisk[risk].orEmpty().size,
                iconRes = risk.iconRes,
                onClick = {
                    onAction(
                        MultiwardenHealthAction.SectionClick(
                            section = MultiwardenHealthState.Section.Risk(risk = risk),
                        ),
                    )
                },
                cardStyle = PasswordRisk.entries.toListItemCardStyle(index = index),
                modifier = Modifier.testTag(tag = "MultiwardenHealthRow_$risk"),
            )
        }
    }
    item(key = "clean_up") {
        SectionHeader(label = stringResource(id = R.string.multiwarden_clean_up))
        MultiwardenHealthRow(
            text = stringResource(id = R.string.multiwarden_duplicates),
            description = stringResource(
                id = if (state.duplicateCount == 0) {
                    R.string.multiwarden_no_duplicates_description
                } else {
                    R.string.multiwarden_duplicates_description
                },
            ),
            count = state.duplicateCount,
            iconRes = BitwardenDrawable.ic_copy,
            onClick = {
                onAction(
                    MultiwardenHealthAction.SectionClick(
                        section = MultiwardenHealthState.Section.Duplicates,
                    ),
                )
            },
            cardStyle = CardStyle.Full,
            modifier = Modifier.testTag(tag = "MultiwardenHealthDuplicatesRow"),
        )
    }
}

@Composable
private fun Summary(
    state: MultiwardenHealthState,
    onAction: (MultiwardenHealthAction) -> Unit,
) {
    val passwords = state.passwords
    Spacer(modifier = Modifier.height(height = 16.dp))
    SummaryTitle(passwords = passwords)
    if (passwords == MultiwardenHealthState.Passwords.Failed) {
        Hint(text = stringResource(id = R.string.multiwarden_health_scan_failed_description))
        BitwardenOutlinedButton(
            label = stringResource(id = BitwardenString.try_again),
            onClick = { onAction(MultiwardenHealthAction.RetryClick) },
            modifier = Modifier
                .testTag(tag = "MultiwardenHealthRetryButton")
                .fillMaxWidth()
                .standardHorizontalMargin(),
        )
    } else if (state.accounts.size > 1) {
        Hint(
            text = stringResource(
                id = R.string.multiwarden_health_accounts,
                state.accounts.size.toString(),
            ),
        )
    } else {
        Spacer(modifier = Modifier.height(height = 16.dp))
    }
}

/**
 * What the password check found, with a spinner while it runs.
 */
@Composable
private fun SummaryTitle(passwords: MultiwardenHealthState.Passwords) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .standardHorizontalMargin()
            .padding(horizontal = 16.dp),
    ) {
        if (passwords == MultiwardenHealthState.Passwords.Checking) {
            BitwardenCircularProgressIndicator(
                modifier = Modifier
                    .testTag(tag = "MultiwardenHealthScanning")
                    .size(size = 24.dp),
            )
        }
        Text(
            text = when (passwords) {
                MultiwardenHealthState.Passwords.Checking -> {
                    stringResource(id = R.string.multiwarden_scanning_your_vault)
                }

                MultiwardenHealthState.Passwords.Failed -> {
                    stringResource(id = R.string.multiwarden_health_scan_failed)
                }

                is MultiwardenHealthState.Passwords.Ready -> if (passwords.atRiskCount > 0) {
                    stringResource(
                        id = R.string.multiwarden_passwords_need_fixing,
                        passwords.atRiskCount.toString(),
                        passwords.totalCount.toString(),
                    )
                } else {
                    stringResource(id = R.string.multiwarden_vault_is_healthy)
                }
            },
            style = BitwardenTheme.typography.titleMedium,
            color = BitwardenTheme.colorScheme.text.primary,
            modifier = Modifier.testTag(tag = "MultiwardenHealthSummary"),
        )
    }
}

/**
 * The logins with a password at [risk].
 */
internal fun LazyListScope.riskItems(
    state: MultiwardenHealthState,
    risk: PasswordRisk,
    onAction: (MultiwardenHealthAction) -> Unit,
) {
    val logins = (state.passwords as? MultiwardenHealthState.Passwords.Ready)
        ?.atRisk
        ?.get(risk)
        .orEmpty()
    item(key = "hint") {
        Hint(
            text = stringResource(
                id = if (logins.isEmpty()) risk.noneRes else risk.descriptionRes,
            ),
        )
    }
    itemsIndexed(items = logins, key = { _, item -> "login_${item.id}" }) { index, item ->
        MultiwardenHealthItemRow(
            item = item,
            badges = state.badges(userIds = listOf(item.userId)),
            cardStyle = logins.toListItemCardStyle(index = index),
            onAction = onAction,
        )
    }
}

/**
 * The duplicates: first those that can be merged, by account, then those left to the user.
 */
internal fun LazyListScope.duplicateItems(
    state: MultiwardenHealthState,
    onAction: (MultiwardenHealthAction) -> Unit,
) {
    item(key = "hint") {
        Hint(
            text = stringResource(
                id = if (state.duplicateCount == 0) {
                    R.string.multiwarden_no_duplicates
                } else {
                    R.string.multiwarden_duplicates_hint
                },
            ),
        )
    }
    if (state.ready.isNotEmpty()) {
        item(key = "ready") {
            SectionHeader(
                label = stringResource(id = R.string.multiwarden_ready_to_merge),
                count = state.ready.size,
            )
            MergeAllButton(count = state.ready.size, onAction = onAction)
        }
        state
            .ready
            .groupBy { it.userIds.first() }
            .forEach { (userId, groups) ->
                val account = state.badges(userIds = listOf(userId)).firstOrNull()
                if (account != null) {
                    item(key = "account_$userId") {
                        MultiwardenHealthAccountHeader(account = account)
                    }
                }
                groupItems(state = state, groups = groups, onAction = onAction)
            }
    }
    if (state.manual.isNotEmpty()) {
        item(key = "manual") {
            SectionHeader(
                label = stringResource(id = R.string.multiwarden_check_by_hand),
                count = state.manual.size,
            )
        }
        groupItems(state = state, groups = state.manual, onAction = onAction)
    }
}

private fun LazyListScope.groupItems(
    state: MultiwardenHealthState,
    groups: List<MultiwardenHealthState.Group>,
    onAction: (MultiwardenHealthAction) -> Unit,
) {
    itemsIndexed(items = groups, key = { _, group -> "group_${group.key}" }) { _, group ->
        MultiwardenHealthGroup(
            group = group,
            isOpen = group.key in state.openKeys,
            badges = state::badges,
            onAction = onAction,
        )
        Spacer(modifier = Modifier.height(height = 8.dp))
    }
}

@Composable
private fun MergeAllButton(count: Int, onAction: (MultiwardenHealthAction) -> Unit) {
    if (count < 2) return
    BitwardenOutlinedButton(
        label = stringResource(id = R.string.multiwarden_merge_all, count.toString()),
        onClick = { onAction(MultiwardenHealthAction.MergeAllClick) },
        modifier = Modifier
            .testTag(tag = "MultiwardenMergeAllButton")
            .fillMaxWidth()
            .standardHorizontalMargin()
            .padding(bottom = 8.dp),
    )
}

@Composable
private fun SectionHeader(label: String, count: Int? = null) {
    Spacer(modifier = Modifier.height(height = 16.dp))
    BitwardenListHeaderText(
        label = label,
        supportingLabel = count?.toString(),
        modifier = Modifier
            .fillMaxWidth()
            .standardHorizontalMargin()
            .padding(horizontal = 16.dp),
    )
    Spacer(modifier = Modifier.height(height = 8.dp))
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = BitwardenTheme.typography.bodyMedium,
        color = BitwardenTheme.colorScheme.text.secondary,
        modifier = Modifier
            .fillMaxWidth()
            .standardHorizontalMargin()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 16.dp),
    )
}

@get:DrawableRes
private val PasswordRisk.iconRes: Int
    get() = when (this) {
        PasswordRisk.EXPOSED -> BitwardenDrawable.ic_warning
        PasswordRisk.WEAK -> BitwardenDrawable.ic_unlocked
        PasswordRisk.REUSED -> BitwardenDrawable.ic_refresh
    }

@get:StringRes
private val PasswordRisk.descriptionRes: Int
    get() = when (this) {
        PasswordRisk.EXPOSED -> R.string.multiwarden_exposed_passwords_description
        PasswordRisk.WEAK -> R.string.multiwarden_weak_passwords_description
        PasswordRisk.REUSED -> R.string.multiwarden_reused_passwords_description
    }

@get:StringRes
private val PasswordRisk.noneRes: Int
    get() = when (this) {
        PasswordRisk.EXPOSED -> R.string.multiwarden_exposed_passwords_none
        PasswordRisk.WEAK -> R.string.multiwarden_weak_passwords_none
        PasswordRisk.REUSED -> R.string.multiwarden_reused_passwords_none
    }
