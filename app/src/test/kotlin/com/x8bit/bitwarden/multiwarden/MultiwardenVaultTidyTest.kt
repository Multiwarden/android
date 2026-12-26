package com.x8bit.bitwarden.multiwarden

import com.bitwarden.vault.CipherView
import com.bitwarden.vault.FieldType
import com.bitwarden.vault.FieldView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockLoginView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockSdkFido2CredentialList
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockUriView
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class MultiwardenVaultTidyTest {
    @Test
    fun `duplicates should be found by website and username, across accounts`() {
        val groups = listOf(
            alice(login("a", uri = "https://www.example.com", username = "Me@Example.com")),
            bob(login("b", uri = "https://example.com/other", revised = "2026-01-01")),
            alice(login("c", uri = "https://other.com")),
        )
            .findDuplicateGroups()

        assertEquals(listOf("example.com"), groups.map { it.site })
        // The most recently changed copy comes first.
        assertEquals(listOf("b", "a"), groups.first().items.map { it.cipher.id })
    }

    @Test
    fun `logins without a website or username should not be duplicates`() {
        assertEquals(
            emptyList<DuplicateGroup>(),
            listOf(
                alice(login("a", uri = null)),
                alice(login("b", uri = null)),
                alice(login("c", username = "")),
                alice(login("d", username = "")),
            )
                .findDuplicateGroups(),
        )
    }

    @Test
    fun `items in the trash or the archive should not be duplicates`() {
        assertEquals(
            emptyList<DuplicateGroup>(),
            listOf(
                alice(login("a")),
                alice(login("b").copy(deletedDate = NOW)),
                alice(login("c").copy(archivedDate = NOW)),
            )
                .findDuplicateGroups(),
        )
    }

    @Test
    fun `merging should keep the newest copy and leave other accounts and organizations alone`() {
        val plan = listOf(
            alice(login("new", uri = "https://example.com", revised = "2026-01-01")),
            alice(login("old", uri = "https://example.com/app", revised = "2024-01-01")),
            bob(login("bobs")),
            alice(login("organization").copy(organizationId = "organizationId")),
        )
            .findDuplicateGroups()
            .single()
            .toMergePlanOrNull()

        assertEquals("new", plan?.keep?.cipher?.id)
        assertEquals(listOf("old"), plan?.remove?.map { it.cipher.id })
        assertEquals(
            listOf("https://example.com", "https://example.com/app"),
            plan?.uris?.map { it.uri },
        )
        // The kept copy's own websites keep their match detection.
        assertEquals(plan?.keep?.cipher?.login?.uris?.first(), plan?.uris?.first())
    }

    @Test
    fun `there should be nothing to merge when every copy is in another account`() {
        assertNull(
            listOf(alice(login("a")), bob(login("b")))
                .findDuplicateGroups()
                .single()
                .toMergePlanOrNull(),
        )
    }

    @Test
    fun `a passkey or authenticator key should not be lost in a merge`() {
        val withPasskey = login("passkey").let {
            it.copy(
                login = it.login?.copy(
                    fido2Credentials = createMockSdkFido2CredentialList(number = 1),
                ),
            )
        }
        val withTotp = login("totp").let { it.copy(login = it.login?.copy(totp = "secret")) }

        assertNull(
            listOf(
                alice(login("new", revised = "2026-01-01")),
                alice(withPasskey),
                alice(withTotp),
            )
                .findDuplicateGroups()
                .single()
                .toMergePlanOrNull(),
        )
    }

    @Test
    fun `old passwords should be listed oldest first`() {
        val items = listOf(
            alice(login("recent", passwordRevised = "2026-06-01")),
            alice(login("old", passwordRevised = "2024-01-01")),
            alice(login("never changed", passwordRevised = null)),
        )

        assertEquals(
            listOf("never changed", "old"),
            items
                .findOldPasswords(cutoff = NOW.minusMonths(months = 12, zone = ZoneOffset.UTC))
                .map { it.cipher.id },
        )
    }

    @Test
    fun `items should be listed when they expire soon, soonest first`() {
        val items = listOf(
            alice(expiring("later", date = "2027-06-01")),
            alice(expiring("soon", date = "20-12-2026")),
            alice(expiring("past", date = "2026-01-01")),
            alice(expiring("no date", date = "soon")),
            alice(expiring("no such date", date = "2026-02-31")),
        )

        assertEquals(
            listOf(
                "past" to LocalDate.of(2026, 1, 1),
                "soon" to LocalDate.of(2026, 12, 20),
            ),
            items
                .findExpiring(limit = LocalDate.of(2026, 12, 31))
                .map { (item, expires) -> item.cipher.id to expires },
        )
    }
}

private val NOW: Instant = Instant.parse("2026-12-01T00:00:00Z")

private fun alice(cipher: CipherView) = OwnedCipher(userId = "alice", cipher = cipher)
private fun bob(cipher: CipherView) = OwnedCipher(userId = "bob", cipher = cipher)

private fun login(
    id: String,
    uri: String? = "https://example.com/login",
    username: String = "me@example.com",
    revised: String = "2025-01-01",
    passwordRevised: String? = null,
): CipherView = createMockCipherView(
    number = 1,
    organizationId = null,
    login = createMockLoginView(
        number = 1,
        totp = null,
        uris = listOfNotNull(uri?.let { createMockUriView(number = 1, uri = it) }),
        fido2Credentials = null,
        username = username,
    )
        .copy(passwordRevisionDate = passwordRevised?.toInstant()),
)
    .copy(
        id = id,
        creationDate = "2020-01-01".toInstant(),
        revisionDate = revised.toInstant(),
    )

private fun expiring(id: String, date: String): CipherView = login(id).copy(
    fields = listOf(
        FieldView(name = "Expires", value = date, type = FieldType.TEXT, linkedId = null),
    ),
)

private fun String.toInstant(): Instant = Instant.parse("${this}T00:00:00Z")
