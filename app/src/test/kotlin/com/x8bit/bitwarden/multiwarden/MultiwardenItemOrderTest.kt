package com.x8bit.bitwarden.multiwarden

import com.bitwarden.data.datasource.disk.base.FakeSharedPreferences
import com.x8bit.bitwarden.data.platform.manager.event.OrganizationEventManager
import com.x8bit.bitwarden.data.platform.manager.model.OrganizationEvent
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherListView
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class MultiwardenItemOrderTest {
    private val sharedPreferences = FakeSharedPreferences()

    @Test
    fun `items should be sorted by name, or newest first with ties by name`() {
        assertEquals(listOf("a", "b", "c"), sortedNames(itemSort = MultiwardenItemSort.NAME))
        assertEquals(listOf("b", "a", "c"), sortedNames(itemSort = MultiwardenItemSort.MODIFIED))
        assertEquals(listOf("c", "a", "b"), sortedNames(itemSort = MultiwardenItemSort.CREATED))
    }

    @Test
    fun `items that were never used should go last`() {
        assertEquals(
            listOf("c", "b", "a"),
            sortedNames(
                itemSort = MultiwardenItemSort.LAST_USED,
                usedAt = mapOf("mockId-1" to 2L, "mockId-3" to 1L),
            ),
        )
    }

    @Test
    fun `using an item should be remembered and still reported`() {
        val organizationEventManager: OrganizationEventManager = mockk {
            every { trackEvent(event = any()) } just runs
        }
        val eventManager = MultiwardenEventManager(
            organizationEventManager = organizationEventManager,
            lastUsed = createLastUsed(),
        )
        val used = OrganizationEvent.CipherClientCopiedPassword(cipherId = "used")
        val shown = OrganizationEvent.CipherClientToggledPasswordVisible(cipherId = "shown")

        eventManager.trackEvent(event = used)
        eventManager.trackEvent(event = shown)

        assertEquals(mapOf("used" to NOW.toEpochMilli()), createLastUsed().usedAtFlow.value)
        verify {
            organizationEventManager.trackEvent(event = used)
            organizationEventManager.trackEvent(event = shown)
        }
    }

    private fun createLastUsed() = MultiwardenLastUsed(
        clock = Clock.fixed(NOW, ZoneOffset.UTC),
        sharedPreferences = sharedPreferences,
        json = Json,
    )

    private fun sortedNames(
        itemSort: MultiwardenItemSort,
        usedAt: Map<String, Long> = emptyMap(),
    ): List<String> = listOf(
        createMockCipherListView(number = 1, name = "c", creationDate = NOW),
        createMockCipherListView(number = 2, name = "a"),
        createMockCipherListView(number = 3, name = "b", revisionDate = NOW),
    )
        .sortedInOrder(itemSort = itemSort, usedAt = usedAt)
        .map { it.name }
}

private val NOW: Instant = Instant.parse("2026-12-26T12:00:00Z")
