package com.x8bit.bitwarden.multiwarden

import com.bitwarden.core.data.manager.dispatcher.DispatcherManager
import com.bitwarden.vault.CipherType
import com.x8bit.bitwarden.data.auth.datasource.sdk.model.PasswordStrength
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.BreachCountResult
import com.x8bit.bitwarden.data.auth.repository.model.PasswordStrengthResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * How many passwords are looked up in data breaches at the same time.
 */
private const val MAX_LOOKUPS: Int = 8

/**
 * Multiwarden: what can be wrong with a password, most serious first.
 */
enum class PasswordRisk {
    EXPOSED,
    WEAK,
    REUSED,
}

/**
 * Multiwarden: the password health of every unlocked account together.
 *
 * @property totalCount How many logins were checked.
 * @property atRisk Each login that needs a new password, once, under its most serious risk.
 */
data class HealthReport(
    val totalCount: Int,
    val atRisk: Map<PasswordRisk, List<OwnedCipher>>,
) {
    /**
     * How many logins need a new password.
     */
    val atRiskCount: Int get() = atRisk.values.sumOf { it.size }
}

/**
 * Multiwarden: the result of checking one password. The password itself is not kept.
 */
data class PasswordScore(
    val isExposed: Boolean,
    val isWeak: Boolean,
)

/**
 * Multiwarden: checks the passwords for Settings → Health, with the same strength and breach
 * checks as Bitwarden's own screens. Only the first five characters of a password's hash leave the
 * device.
 *
 * Results are remembered per revision of an item, so a changed item is the only one checked again.
 */
class MultiwardenHealthChecker(
    private val authRepository: AuthRepository,
    private val dispatcherManager: DispatcherManager,
) {
    private val scores: MutableMap<String, PasswordScore> = ConcurrentHashMap()

    /**
     * The report for [ciphers], or `null` when a password could not be checked.
     */
    suspend fun check(ciphers: List<OwnedCipher>): HealthReport? =
        withContext(context = dispatcherManager.io) {
            val logins = ciphers.healthLogins()
            scores.keys.retainAll(logins.map { it.scoreKey }.toSet())
            val semaphore = Semaphore(permits = MAX_LOOKUPS)
            val loginScores = logins
                .map { login -> async { semaphore.withPermit { login.score() } } }
                .awaitAll()
            if (loginScores.any { it == null }) {
                null
            } else {
                logins.zip(loginScores.filterNotNull()).toHealthReport()
            }
        }

    private suspend fun OwnedCipher.score(): PasswordScore? =
        scores[scoreKey] ?: check(login = this)?.also { scores[scoreKey] = it }

    private suspend fun check(login: OwnedCipher): PasswordScore? {
        val password = login.cipher.login?.password.orEmpty()
        val strength = authRepository.getPasswordStrength(
            email = login.cipher.login?.username.orEmpty(),
            password = password,
        )
        val breaches = authRepository.getPasswordBreachCount(password = password)
        return if (
            strength is PasswordStrengthResult.Success &&
            breaches is BreachCountResult.Success
        ) {
            PasswordScore(
                isExposed = breaches.breachCount > 0,
                isWeak = strength.passwordStrength < PasswordStrength.LEVEL_3,
            )
        } else {
            null
        }
    }

    /** An item's revision date moves whenever it is saved, so this changes with its password. */
    private val OwnedCipher.scoreKey: String
        get() = "$userId|${cipher.id}|${cipher.revisionDate}"
}

/**
 * The logins that the report covers: personal ones with a password, not in the trash.
 */
fun List<OwnedCipher>.healthLogins(): List<OwnedCipher> = filter { (_, cipher) ->
    cipher.type == CipherType.LOGIN &&
        cipher.organizationId == null &&
        cipher.deletedDate == null &&
        !cipher.login?.password.isNullOrEmpty()
}

/**
 * Builds the report from each login and its score. Copies of one login, in one account or several,
 * are duplicates and not reuse, so a password is reused when different logins have it.
 */
fun List<Pair<OwnedCipher, PasswordScore>>.toHealthReport(): HealthReport {
    val reusedPasswords = this
        .groupBy(
            keySelector = { (login, _) -> login.cipher.login?.password },
            valueTransform = { (login, _) ->
                login.cipher.siteAndUsernameOrNull() ?: login.cipher.id
            },
        )
        .filterValues { it.distinct().size > 1 }
        .keys
    val byRisk = this
        .groupBy(
            keySelector = { (login, score) ->
                when {
                    score.isExposed -> PasswordRisk.EXPOSED
                    score.isWeak -> PasswordRisk.WEAK
                    login.cipher.login?.password in reusedPasswords -> PasswordRisk.REUSED
                    else -> null
                }
            },
            valueTransform = { (login, _) -> login },
        )
    return HealthReport(
        totalCount = size,
        atRisk = PasswordRisk.entries.associateWith { risk ->
            byRisk[risk].orEmpty().sortedBy { it.cipher.name.lowercase() }
        },
    )
}
