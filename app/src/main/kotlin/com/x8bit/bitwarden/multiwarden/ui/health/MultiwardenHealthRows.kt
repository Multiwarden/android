package com.x8bit.bitwarden.multiwarden.ui.health

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bitwarden.ui.platform.base.util.cardStyle
import com.bitwarden.ui.platform.base.util.mirrorIfRtl
import com.bitwarden.ui.platform.base.util.standardHorizontalMargin
import com.bitwarden.ui.platform.components.account.model.AccountSummary
import com.bitwarden.ui.platform.components.badge.BitwardenStatusBadge
import com.bitwarden.ui.platform.components.button.BitwardenOutlinedButton
import com.bitwarden.ui.platform.components.model.CardStyle
import com.bitwarden.ui.platform.components.util.rememberVectorPainter
import com.bitwarden.ui.platform.resource.BitwardenDrawable
import com.bitwarden.ui.platform.theme.BitwardenTheme
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.multiwarden.ui.MultiwardenCombinedAvatars

/**
 * A row of the overview, with how many logins its list has.
 */
@Composable
internal fun MultiwardenHealthRow(
    text: String,
    count: Int,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    cardStyle: CardStyle,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    CardRow(
        text = text,
        description = description,
        onClick = onClick,
        cardStyle = cardStyle,
        modifier = modifier,
        leadingContent = {
            Icon(
                painter = rememberVectorPainter(
                    id = if (count == 0) BitwardenDrawable.ic_check_mark else iconRes,
                ),
                contentDescription = null,
                tint = BitwardenTheme.colorScheme.icon.primary,
                modifier = Modifier.size(size = 24.dp),
            )
        },
    ) {
        Text(
            text = count.toString(),
            style = BitwardenTheme.typography.bodyLarge,
            color = BitwardenTheme.colorScheme.text.primary,
        )
        Icon(
            painter = rememberVectorPainter(id = BitwardenDrawable.ic_chevron_right),
            contentDescription = null,
            tint = BitwardenTheme.colorScheme.icon.primary,
            modifier = Modifier
                .mirrorIfRtl()
                .size(size = 16.dp),
        )
    }
}

/**
 * An item, with what a merge does with it, or else the account it is in.
 */
@Composable
internal fun MultiwardenHealthItemRow(
    item: MultiwardenHealthState.Item,
    badges: List<AccountSummary>,
    cardStyle: CardStyle,
    onAction: (MultiwardenHealthAction) -> Unit,
) {
    CardRow(
        text = item.name,
        description = item.details(),
        onClick = { onAction(MultiwardenHealthAction.ItemClick(item = item)) },
        cardStyle = cardStyle,
        modifier = Modifier.testTag(tag = "MultiwardenHealthItem"),
    ) {
        when (item.outcome) {
            MultiwardenHealthState.Outcome.KEEP -> BitwardenStatusBadge(
                label = stringResource(id = R.string.multiwarden_keep),
                colors = BitwardenTheme.colorScheme.statusBadge.success,
            )

            MultiwardenHealthState.Outcome.TRASH -> BitwardenStatusBadge(
                label = stringResource(id = R.string.multiwarden_to_trash),
                colors = BitwardenTheme.colorScheme.statusBadge.warning,
            )

            null -> AccountBadges(accounts = badges)
        }
    }
}

/**
 * A duplicate login on one line. It opens to show its copies, and what a merge does with each.
 */
@Composable
internal fun MultiwardenHealthGroup(
    group: MultiwardenHealthState.Group,
    isOpen: Boolean,
    badges: (userIds: List<String>) -> List<AccountSummary>,
    onAction: (MultiwardenHealthAction) -> Unit,
) {
    Column {
        CardRow(
            text = group.site,
            description = group
                .reasonRes
                ?.let { stringResource(id = it) }
                ?: "${group.copiesLabel()} · ${group.username}",
            onClick = { onAction(MultiwardenHealthAction.GroupClick(key = group.key)) },
            cardStyle = if (isOpen) CardStyle.Top() else CardStyle.Full,
            modifier = Modifier.testTag(tag = "MultiwardenHealthGroup"),
        ) {
            if (group.reasonRes == null) {
                BitwardenOutlinedButton(
                    label = stringResource(id = R.string.multiwarden_merge),
                    onClick = { onAction(MultiwardenHealthAction.MergeClick(key = group.key)) },
                    modifier = Modifier.testTag(tag = "MultiwardenMergeButton"),
                )
            } else {
                AccountBadges(accounts = badges(group.userIds))
            }
            Icon(
                painter = rememberVectorPainter(
                    id = if (isOpen) {
                        BitwardenDrawable.ic_chevron_up_small
                    } else {
                        BitwardenDrawable.ic_chevron_down_small
                    },
                ),
                contentDescription = null,
                tint = BitwardenTheme.colorScheme.icon.primary,
                modifier = Modifier.size(size = 16.dp),
            )
        }
        if (isOpen) {
            group.items.forEachIndexed { index, item ->
                MultiwardenHealthItemRow(
                    item = item,
                    badges = badges(listOf(item.userId)),
                    cardStyle = if (index == group.items.lastIndex) {
                        CardStyle.Bottom
                    } else {
                        CardStyle.Middle()
                    },
                    onAction = onAction,
                )
            }
        }
    }
}

/**
 * The account whose duplicates follow.
 */
@Composable
internal fun MultiwardenHealthAccountHeader(account: AccountSummary) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
        modifier = Modifier
            .testTag(tag = "MultiwardenHealthAccount")
            .fillMaxWidth()
            .standardHorizontalMargin()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        MultiwardenCombinedAvatars(accountSummaries = listOf(account))
        Text(
            text = account.multiwardenLabel,
            style = BitwardenTheme.typography.bodyMedium,
            color = BitwardenTheme.colorScheme.text.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MultiwardenHealthState.Group.copiesLabel(): String =
    stringResource(id = R.string.multiwarden_copies, items.size.toString())

@Composable
private fun AccountBadges(accounts: List<AccountSummary>) {
    if (accounts.isEmpty()) return
    val description = accounts.joinToString { it.multiwardenLabel }
    MultiwardenCombinedAvatars(
        accountSummaries = accounts,
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
    )
}

@Composable
private fun CardRow(
    text: String,
    description: String?,
    onClick: () -> Unit,
    cardStyle: CardStyle,
    modifier: Modifier = Modifier,
    leadingContent: @Composable RowScope.() -> Unit = {},
    trailingContent: @Composable RowScope.() -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
        modifier = modifier
            .fillMaxWidth()
            .standardHorizontalMargin()
            .defaultMinSize(minHeight = 60.dp)
            .cardStyle(
                cardStyle = cardStyle,
                onClick = onClick,
                role = Role.Button,
                paddingHorizontal = 16.dp,
                paddingVertical = 6.dp,
            ),
    ) {
        leadingContent()
        Column(modifier = Modifier.weight(weight = 1f)) {
            Text(
                text = text,
                style = BitwardenTheme.typography.bodyLarge,
                color = BitwardenTheme.colorScheme.text.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            description?.let {
                Text(
                    text = it,
                    style = BitwardenTheme.typography.bodyMedium,
                    color = BitwardenTheme.colorScheme.text.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailingContent()
    }
}
