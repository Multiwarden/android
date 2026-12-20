package com.x8bit.bitwarden.multiwarden.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bitwarden.ui.platform.base.util.interactiveBorder
import com.bitwarden.ui.platform.base.util.toSafeOverlayColor
import com.bitwarden.ui.platform.base.util.toUnscaledTextUnit
import com.bitwarden.ui.platform.components.account.model.AccountSummary
import com.bitwarden.ui.platform.components.account.util.initials
import com.bitwarden.ui.platform.theme.BitwardenTheme
import com.bitwarden.ui.platform.theme.type.bitwardenFontFamily
import com.x8bit.bitwarden.R

/**
 * The most avatars shown side by side for the combined vault.
 */
private const val MAX_COMBINED_AVATARS: Int = 3

/**
 * How much of an avatar the next avatar covers.
 */
private const val AVATAR_OVERLAP_FRACTION: Float = 0.4f

/**
 * The initials' font size and line height, relative to the avatar's size.
 */
private const val INITIALS_FONT_SIZE_FRACTION: Float = 0.45f
private const val INITIALS_LINE_HEIGHT_FRACTION: Float = 0.55f

/**
 * Multiwarden: the accounts whose vaults the combined vault shows (the active account and every
 * other unlocked account), at most [MAX_COMBINED_AVATARS], active account first.
 */
internal fun List<AccountSummary>.combinedVaultAccounts(): List<AccountSummary> =
    filter {
        it.status == AccountSummary.Status.ACTIVE || it.status == AccountSummary.Status.UNLOCKED
    }
        .sortedByDescending { it.isActive }
        .take(MAX_COMBINED_AVATARS)

/**
 * Multiwarden: the avatars of the combined vault's accounts, overlapping, as the browser extension
 * and desktop app show the combined vault.
 *
 * @param accountSummaries Every account in the account switcher; the unlocked ones are shown.
 * @param avatarSize The size of each avatar.
 */
@Composable
fun MultiwardenCombinedAvatars(
    accountSummaries: List<AccountSummary>,
    modifier: Modifier = Modifier,
    avatarSize: Dp = 24.dp,
) {
    val overlap = avatarSize * AVATAR_OVERLAP_FRACTION
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        accountSummaries.combinedVaultAccounts().forEachIndexed { index, account ->
            val color = account.avatarColor
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .then(if (index == 0) Modifier else Modifier.overlapPrevious(overlap))
                    .size(avatarSize)
                    .border(
                        width = 1.5.dp,
                        color = BitwardenTheme.colorScheme.background.secondary,
                        shape = CircleShape,
                    )
                    .clip(CircleShape)
                    .background(color = color),
            ) {
                Text(
                    text = account.initials,
                    style = TextStyle(
                        fontSize = (avatarSize * INITIALS_FONT_SIZE_FRACTION)
                            .toUnscaledTextUnit(),
                        lineHeight = (avatarSize * INITIALS_LINE_HEIGHT_FRACTION)
                            .toUnscaledTextUnit(),
                        fontFamily = bitwardenFontFamily,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = color.toSafeOverlayColor(),
                )
            }
        }
    }
}

/**
 * Moves an avatar [overlap] towards the start, over the avatar before it, and takes that much
 * less room in the row.
 */
private fun Modifier.overlapPrevious(overlap: Dp): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val shift = overlap.roundToPx()
        layout(width = (placeable.width - shift).coerceAtLeast(0), height = placeable.height) {
            placeable.placeRelative(x = -shift, y = 0)
        }
    }

/**
 * Multiwarden: the top app bar's account button while the combined vault is on. It shows the
 * combined vault's accounts instead of the active account's initials, so it is clear that the
 * vault shows every unlocked account.
 *
 * @param accountSummaries Every account in the account switcher.
 * @param onClick Called when the button is clicked (it opens the account switcher).
 */
@Composable
fun MultiwardenCombinedActionItem(
    accountSummaries: List<AccountSummary>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val contentDescription = stringResource(id = R.string.multiwarden_combined)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .testTag(tag = "CurrentActiveAccount")
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(BitwardenTheme.shapes.button)
            .interactiveBorder(
                interactionSource = interactionSource,
                shape = BitwardenTheme.shapes.button,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = BitwardenTheme.colorScheme.background.pressed),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = 8.dp),
    ) {
        MultiwardenCombinedAvatars(accountSummaries = accountSummaries)
    }
}
