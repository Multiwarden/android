package com.x8bit.bitwarden.multiwarden

import com.bitwarden.vault.CipherRepromptType
import com.bitwarden.vault.CipherView
import com.bitwarden.vault.PasswordHistoryView
import com.bitwarden.vault.UriMatchType
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockAttachmentView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockFieldView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockLoginView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockSdkFido2CredentialList
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockUriView
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant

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
            plan?.merged?.login?.uris?.map { it.uri },
        )
        // The kept copy's own websites keep their match detection.
        assertEquals(plan?.keep?.cipher?.login?.uris?.first(), plan?.merged?.login?.uris?.first())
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
    fun `a copy with another password should be left to the user, whichever changed last`() {
        val group = listOf(
            alice(login("current", password = "new", revised = "2025-01-01")),
            alice(login("edited", password = "old", revised = "2026-01-01")),
        )
            .findDuplicateGroups()
            .single()

        assertNull(group.toMergePlanOrNull())
        assertEquals(ManualReason.PASSWORD, group.toManualReason())
    }

    @Test
    fun `notes, custom fields and attachments should not be lost in a merge`() {
        val keep = login("new", revised = "2026-01-01")
        listOf(
            login("notes").copy(notes = "only here"),
            login("fields").copy(fields = listOf(createMockFieldView(number = 1))),
            login("attachment").copy(attachments = listOf(createMockAttachmentView(number = 1))),
        )
            .forEach { copy ->
                val group = listOf(alice(keep), alice(copy)).findDuplicateGroups().single()

                assertNull(group.toMergePlanOrNull(), "${copy.id}")
                assertEquals(ManualReason.DETAILS, group.toManualReason())
            }
    }

    @Test
    fun `an earlier password should not be lost in a merge`() {
        val keep = login("new", revised = "2026-01-01")
            .copy(passwordHistory = listOf(earlierPassword("older")))
        val known = login("known")
            .copy(passwordHistory = listOf(earlierPassword("older"), earlierPassword("password")))
        val unknown = login("unknown")
            .copy(passwordHistory = listOf(earlierPassword("oldest")))

        val plan = listOf(alice(keep), alice(known), alice(unknown))
            .findDuplicateGroups()
            .single()
            .toMergePlanOrNull()

        assertEquals(listOf("known"), plan?.remove?.map { it.cipher.id })
    }

    @Test
    fun `the kept copy should take over what it does not have itself`() {
        val merged = MergePlan(
            keep = alice(login("new").withMatch(match = null)),
            remove = listOf(
                alice(
                    login("old")
                        .withMatch(match = UriMatchType.EXACT)
                        .copy(
                            folderId = "folder",
                            favorite = true,
                            reprompt = CipherRepromptType.PASSWORD,
                        ),
                ),
                alice(
                    login("older", uri = "https://example.com/app")
                        .withMatch(match = UriMatchType.NEVER),
                ),
            ),
        )
            .merged

        assertEquals("new", merged.id)
        assertEquals(
            listOf(UriMatchType.EXACT, UriMatchType.NEVER),
            merged.login?.uris?.map { it.match },
        )
        assertEquals("folder", merged.folderId)
        assertEquals(true, merged.favorite)
        assertEquals(CipherRepromptType.PASSWORD, merged.reprompt)
    }

    @Test
    fun `the kept copy's own folder and match detection should win`() {
        val keep = login("new").withMatch(match = UriMatchType.HOST).copy(folderId = "folder")
        val old = login("old").withMatch(match = UriMatchType.EXACT).copy(folderId = "other")

        assertEquals(keep, MergePlan(keep = alice(keep), remove = listOf(alice(old))).merged)
    }

    @Test
    fun `copies in one account should merge when another account has the newest copy`() {
        val plan = listOf(
            bob(login("bobs", revised = "2026-01-01")),
            alice(login("a1", revised = "2025-01-01")),
            alice(login("a2", revised = "2024-01-01")),
        )
            .findDuplicateGroups()
            .single()
            .toMergePlanOrNull()

        assertEquals("a1", plan?.keep?.cipher?.id)
        assertEquals(listOf("a2"), plan?.remove?.map { it.cipher.id })
    }

    @Test
    fun `another port should be another website`() {
        assertEquals(
            listOf("10.0.0.5"),
            listOf(
                alice(login("a", uri = "https://10.0.0.5:8080")),
                alice(login("b", uri = "https://10.0.0.5:9443/login")),
                alice(login("c", uri = "https://10.0.0.5:443")),
                alice(login("d", uri = "https://10.0.0.5")),
            )
                .findDuplicateGroups()
                .map { it.site },
        )
    }

    @Test
    fun `the reason should say what is in the way of a merge`() {
        assertEquals(
            ManualReason.ACCOUNTS,
            listOf(alice(login("a")), bob(login("b")))
                .findDuplicateGroups()
                .single()
                .toManualReason(),
        )
        assertEquals(
            ManualReason.ORGANIZATION,
            listOf(
                alice(login("a")),
                alice(login("b").copy(organizationId = "organizationId")),
            )
                .findDuplicateGroups()
                .single()
                .toManualReason(),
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
    password: String = "password",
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
        .copy(password = password),
)
    .copy(
        notes = null,
        fields = null,
        attachments = null,
        passwordHistory = null,
        folderId = null,
        favorite = false,
        reprompt = CipherRepromptType.NONE,
        id = id,
        creationDate = "2020-01-01".toInstant(),
        revisionDate = revised.toInstant(),
    )

private fun String.toInstant(): Instant = Instant.parse("${this}T00:00:00Z")

private fun CipherView.withMatch(match: UriMatchType?): CipherView = copy(
    login = login?.copy(uris = login?.uris?.map { it.copy(match = match) }),
)

private fun earlierPassword(password: String) =
    PasswordHistoryView(password = password, lastUsedDate = NOW)
