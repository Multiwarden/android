package com.x8bit.bitwarden.multiwarden

import app.cash.turbine.test
import com.bitwarden.core.data.manager.dispatcher.FakeDispatcherManager
import com.bitwarden.core.data.repository.model.DataState
import com.bitwarden.data.datasource.disk.base.FakeSharedPreferences
import com.bitwarden.data.repository.model.Environment
import com.bitwarden.data.repository.util.baseIconUrl
import com.bitwarden.data.repository.util.baseWebSendUrl
import com.bitwarden.network.model.createMockCipher
import com.bitwarden.policies.PolicyType
import com.bitwarden.vault.CipherListView
import com.bitwarden.vault.CipherListViewType
import com.bitwarden.vault.CipherRepromptType
import com.bitwarden.vault.DecryptCipherListResult
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.data.autofill.util.login
import com.x8bit.bitwarden.data.platform.manager.PolicyManager
import com.x8bit.bitwarden.data.vault.datasource.disk.VaultDiskSource
import com.x8bit.bitwarden.data.vault.datasource.sdk.VaultSdkSource
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCardListView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherListView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCollectionView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockDecryptCipherListResult
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockFolderView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockSendView
import com.x8bit.bitwarden.data.vault.manager.TotpCodeManager
import com.x8bit.bitwarden.data.vault.manager.model.GetCipherResult
import com.x8bit.bitwarden.data.vault.manager.model.VerificationCodeItem
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.data.vault.repository.model.SendData
import com.x8bit.bitwarden.data.vault.repository.model.VaultData
import com.x8bit.bitwarden.ui.vault.feature.itemlisting.model.ListingItemOverflowAction.VaultAction
import com.x8bit.bitwarden.ui.vault.feature.util.toOverflowActions
import com.x8bit.bitwarden.ui.vault.feature.vault.model.VaultFilterType
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant

class MultiwardenCombinedVaultTest {
    private val mutableUserStateFlow = MutableStateFlow<UserState?>(
        userState(
            account(userId = ACTIVE_USER_ID, isVaultUnlocked = true),
            account(userId = OTHER_USER_ID, isVaultUnlocked = true),
        ),
    )
    private val authRepository: AuthRepository = mockk {
        every { userStateFlow } returns mutableUserStateFlow
    }
    private val mutableVaultDataStateFlow =
        MutableStateFlow<DataState<VaultData>>(DataState.Loaded(ACTIVE_VAULT_DATA))
    private val vaultRepository: VaultRepository = mockk {
        every { vaultDataStateFlow } returns mutableVaultDataStateFlow
        every { vaultFilterType } returns VaultFilterType.AllVaults
        every { sendDataStateFlow } returns
            MutableStateFlow(DataState.Loaded(SendData(sendViewList = listOf(ACTIVE_SEND))))
    }
    private val vaultDiskSource: VaultDiskSource = mockk {
        every { getCiphersFlow(userId = OTHER_USER_ID) } returns flowOf(emptyList())
        every { getFoldersFlow(userId = OTHER_USER_ID) } returns flowOf(emptyList())
        every { getCollectionsFlow(userId = OTHER_USER_ID) } returns flowOf(emptyList())
        every { getSendsFlow(userId = OTHER_USER_ID) } returns flowOf(emptyList())
    }
    private val vaultSdkSource: VaultSdkSource = mockk {
        coEvery {
            decryptCipherListWithFailures(userId = OTHER_USER_ID, cipherList = emptyList())
        } returns Result.success(
            DecryptCipherListResult(successes = listOf(OTHER_CIPHER), failures = emptyList()),
        )
        coEvery {
            decryptFolderList(userId = OTHER_USER_ID, folderList = emptyList())
        } returns Result.success(listOf(OTHER_FOLDER))
        coEvery {
            decryptCollectionList(userId = OTHER_USER_ID, collectionList = emptyList())
        } returns Result.success(listOf(SHARED_COLLECTION, OTHER_COLLECTION))
        coEvery {
            decryptSendList(userId = OTHER_USER_ID, sendList = emptyList())
        } returns Result.success(listOf(OTHER_SEND))
    }
    private val totpCodeManager: TotpCodeManager = mockk {
        every {
            getTotpCodesForCipherListViewsStateFlow(userId = any(), cipherListViews = any())
        } answers {
            MutableStateFlow(
                DataState.Loaded(
                    secondArg<List<CipherListView>>().map { verificationCodeItem(cipher = it) },
                ),
            )
        }
    }
    private val policyManager: PolicyManager = mockk {
        every { getUserPolicies(userId = any(), type = any()) } returns emptyList()
    }
    private val sharedPreferences = FakeSharedPreferences()
    private val session = MultiwardenAccountSession()
    private val lastUsed = MultiwardenLastUsed(
        clock = Clock.systemUTC(),
        sharedPreferences = sharedPreferences,
        json = Json,
    )

    private fun createCombinedVault(): MultiwardenCombinedVault = MultiwardenCombinedVaultImpl(
        authRepository = authRepository,
        vaultRepository = vaultRepository,
        vaultDiskSource = vaultDiskSource,
        vaultSdkSource = vaultSdkSource,
        sharedPreferences = sharedPreferences,
        dispatcherManager = FakeDispatcherManager(),
        session = session,
        settings = MultiwardenSettingsImpl(sharedPreferences = sharedPreferences),
        lastUsed = lastUsed,
        totpCodeManager = totpCodeManager,
        policyManager = policyManager,
    )

    @AfterEach
    fun tearDown() {
        MultiwardenIconServers.set(urls = emptyMap())
        MultiwardenArchive.arePremiumNoticesHidden = false
        MultiwardenArchive.isOwnerPremium = emptyMap()
    }

    @Test
    fun `combined vault should be available only while another account is unlocked`() {
        val combinedVault = createCombinedVault()
        assertTrue(combinedVault.isCombinedModeAvailableFlow.value)

        mutableUserStateFlow.value = userState(
            account(userId = ACTIVE_USER_ID, isVaultUnlocked = true),
            account(userId = OTHER_USER_ID, isVaultUnlocked = false),
        )

        assertFalse(combinedVault.isCombinedModeAvailableFlow.value)
    }

    @Test
    fun `setCombinedModeOn should be remembered`() {
        val combinedVault = createCombinedVault()
        assertFalse(combinedVault.isCombinedModeOnFlow.value)

        combinedVault.setCombinedModeOn(isOn = true)

        assertTrue(combinedVault.isCombinedModeOnFlow.value)
        assertTrue(session.isCombinedModeOn)
        session.isCombinedModeOn = false
        assertTrue(createCombinedVault().isCombinedModeOnFlow.value)
        assertTrue(session.isCombinedModeOn)
    }

    @Test
    fun `vaultDataStateFlow should be the active account's data while the vault is not combined`() =
        runTest {
            val combinedVault = createCombinedVault()

            combinedVault.vaultDataStateFlow.test {
                assertEquals(DataState.Loaded(ACTIVE_VAULT_DATA), expectMostRecentItem())
            }
            assertNull(combinedVault.otherOwnerOf(itemId = OTHER_CIPHER_ID))
        }

    @Test
    fun `vaultDataStateFlow should add the other accounts' items and folders, labelled`() =
        runTest {
            val combinedVault = createCombinedVault()
            combinedVault.setCombinedModeOn(isOn = true)

            combinedVault.vaultDataStateFlow.test {
                val vaultData = (expectMostRecentItem() as DataState.Loaded).data
                assertEquals(
                    listOf(
                        "mockSubtitle-1 · $ACTIVE_USER_ID",
                        "mockSubtitle-2 · $OTHER_USER_ID",
                    ),
                    vaultData.decryptCipherListResult.successes.map { it.subtitle },
                )
                assertEquals(
                    listOf("$ACTIVE_USER_ID · mockName-1", "$OTHER_USER_ID · mockName-2"),
                    vaultData.folderViewList.map { it.name },
                )
                assertEquals(
                    OTHER_USER_ID,
                    combinedVault.otherOwnerOf(itemId = OTHER_CIPHER_ID)?.userId,
                )
                assertNull(combinedVault.otherOwnerOf(itemId = ACTIVE_CIPHER_ID))
            }
        }

    @Test
    fun `setItemSort should sort the items of every account together`() = runTest {
        val combinedVault = createCombinedVault()
        combinedVault.setCombinedModeOn(isOn = true)

        combinedVault.vaultDataStateFlow.test {
            assertEquals(
                listOf(ACTIVE_CIPHER_ID, OTHER_CIPHER_ID),
                expectMostRecentItem().data?.decryptCipherListResult?.successes?.map { it.id },
            )

            lastUsed.markUsed(cipherId = OTHER_CIPHER_ID)
            combinedVault.setItemSort(itemSort = MultiwardenItemSort.LAST_USED)

            assertEquals(
                listOf(OTHER_CIPHER_ID, ACTIVE_CIPHER_ID),
                expectMostRecentItem().data?.decryptCipherListResult?.successes?.map { it.id },
            )
        }
    }

    @Test
    fun `vaultDataStateFlow should add the other accounts' collections, shared ones once`() =
        runTest {
            val combinedVault = createCombinedVault()
            combinedVault.setCombinedModeOn(isOn = true)

            combinedVault.vaultDataStateFlow.test {
                val vaultData = (expectMostRecentItem() as DataState.Loaded).data
                assertEquals(
                    listOf(SHARED_COLLECTION, OTHER_COLLECTION),
                    vaultData.collectionViewList,
                )
                assertEquals(
                    OTHER_USER_ID,
                    combinedVault.otherOwnerOf(itemId = OTHER_COLLECTION_ID)?.userId,
                )
                assertNull(combinedVault.otherOwnerOf(itemId = SHARED_COLLECTION.id.orEmpty()))
            }
        }

    @Test
    fun `sendDataFlow should be the active account's Sends while the vault is not combined`() =
        runTest {
            createCombinedVault().sendDataFlow.test {
                assertEquals(
                    DataState.Loaded(SendData(sendViewList = listOf(ACTIVE_SEND))),
                    expectMostRecentItem(),
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `sendDataFlow should add the other accounts' Sends, labelled, on their own server`() =
        runTest {
            val combinedVault = createCombinedVault()
            combinedVault.setCombinedModeOn(isOn = true)

            combinedVault.sendDataFlow.test {
                val sends = (expectMostRecentItem() as DataState.Loaded).data.sendViewList
                assertEquals(
                    listOf("mockName-5 · $ACTIVE_USER_ID", "mockName-6 · $OTHER_USER_ID"),
                    sends.map { it.name },
                )
                assertEquals(
                    OTHER_USER_ID,
                    combinedVault.otherOwnerOf(itemId = OTHER_SEND.id.orEmpty())?.userId,
                )
                val usUrl = Environment.Prod.Us.baseWebSendUrl
                val euUrl = Environment.Prod.Eu.baseWebSendUrl
                assertEquals(
                    "${euUrl}mockAccessId-6/mockKey-6",
                    combinedVault.sendUrlOnOwnServer("${usUrl}mockAccessId-6/mockKey-6"),
                )
                assertEquals(
                    "${usUrl}mockAccessId-5/mockKey-5",
                    combinedVault.sendUrlOnOwnServer("${usUrl}mockAccessId-5/mockKey-5"),
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `vaultDataStateFlow should keep its data while another account's item is opened`() =
        runTest {
            val combinedVault = createCombinedVault()
            combinedVault.setCombinedModeOn(isOn = true)

            combinedVault.vaultDataStateFlow.test {
                val combinedData = expectMostRecentItem()
                session.hold(
                    holder = "itemScreen",
                    userId = OTHER_USER_ID,
                    activeUserId = ACTIVE_USER_ID,
                )
                mutableVaultDataStateFlow.value = DataState.Loading
                expectNoEvents()
                assertEquals(combinedData, combinedVault.vaultDataStateFlow.value)
            }
        }

    @Test
    fun `vaultDataStateFlow should show the active account loading while no item is open`() =
        runTest {
            val combinedVault = createCombinedVault()
            combinedVault.setCombinedModeOn(isOn = true)

            combinedVault.vaultDataStateFlow.test {
                expectMostRecentItem()
                mutableVaultDataStateFlow.value = DataState.Loading
                assertEquals(DataState.Loading, awaitItem())
            }
        }

    @Test
    fun `getOtherAccountCipher should decrypt another account's item with that account`() =
        runTest {
            val cipherView = createMockCipherView(number = 2)
            coEvery {
                vaultDiskSource.getCipher(userId = OTHER_USER_ID, cipherId = OTHER_CIPHER_ID)
            } returns createMockCipher(number = 2)
            coEvery {
                vaultSdkSource.decryptCipher(userId = OTHER_USER_ID, cipher = any())
            } returns Result.success(cipherView)
            val combinedVault = createCombinedVault()
            combinedVault.setCombinedModeOn(isOn = true)

            combinedVault.vaultDataStateFlow.test {
                expectMostRecentItem()
                assertEquals(
                    GetCipherResult.Success(cipherView = cipherView),
                    combinedVault.getOtherAccountCipher(cipherId = OTHER_CIPHER_ID),
                )
                assertNull(combinedVault.getOtherAccountCipher(cipherId = ACTIVE_CIPHER_ID))
            }
        }

    @Test
    fun `getOtherAccountCipher should be null while the vault is not combined`() = runTest {
        val combinedVault = createCombinedVault()

        combinedVault.vaultDataStateFlow.test {
            expectMostRecentItem()
            assertNull(combinedVault.getOtherAccountCipher(cipherId = OTHER_CIPHER_ID))
        }
    }

    @Test
    fun `withOtherVaults should keep an item both accounts can see once, as the active one's`() {
        val shared = createMockCipherListView(number = 1)

        val vaultData = ACTIVE_VAULT_DATA.withOtherVaults(
            active = ACTIVE_ACCOUNT,
            others = listOf(
                OtherVault(
                    account = OTHER_ACCOUNT,
                    ciphers = listOf(shared, OTHER_CIPHER),
                    folders = emptyList(),
                    collections = emptyList(),
                    sends = emptyList(),
                ),
            ),
        )

        assertEquals(
            listOf(ACTIVE_CIPHER_ID, OTHER_CIPHER_ID),
            vaultData.decryptCipherListResult.successes.map { it.id },
        )
    }

    @Test
    fun `isOwnerPremium should follow the item's own account, not the active one`() = runTest {
        setPremiumAccounts(OTHER_USER_ID)
        val combinedVault = createCombinedVault()
        combinedVault.setCombinedModeOn(isOn = true)

        combinedVault.vaultDataStateFlow.test {
            expectMostRecentItem()
            assertFalse(combinedVault.isOwnerPremium(ACTIVE_CIPHER_ID, isActivePremium = false))
            assertTrue(combinedVault.isOwnerPremium(OTHER_CIPHER_ID, isActivePremium = false))

            setPremiumAccounts(ACTIVE_USER_ID)

            assertTrue(combinedVault.isOwnerPremium(ACTIVE_CIPHER_ID, isActivePremium = true))
            assertFalse(combinedVault.isOwnerPremium(OTHER_CIPHER_ID, isActivePremium = true))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `isAnyAccountPremium should only count the other accounts in the combined vault`() {
        setPremiumAccounts(OTHER_USER_ID)
        val combinedVault = createCombinedVault()
        assertFalse(combinedVault.isAnyAccountPremium())

        combinedVault.setCombinedModeOn(isOn = true)
        assertTrue(combinedVault.isAnyAccountPremium())

        setPremiumAccounts()
        assertFalse(combinedVault.isAnyAccountPremium())
    }

    @Test
    fun `the lists should offer the codes of Premium accounts' items only`() = runTest {
        listOf(ACTIVE_USER_ID to ACTIVE_CIPHER_ID, OTHER_USER_ID to OTHER_CIPHER_ID)
            .forEach { (premiumUserId, premiumCipherId) ->
                setPremiumAccounts(premiumUserId)
                val combinedVault = createCombinedVault()
                combinedVault.setCombinedModeOn(isOn = true)

                combinedVault.vaultDataStateFlow.test {
                    val ciphers = expectMostRecentItem()
                        .data
                        ?.decryptCipherListResult
                        ?.successes
                        .orEmpty()
                    // Whichever account is active.
                    listOf(true, false).forEach { isActivePremium ->
                        assertEquals(
                            listOf(premiumCipherId),
                            ciphers
                                .filter { cipher ->
                                    cipher
                                        .toOverflowActions(
                                            hasMasterPassword = true,
                                            isPremiumUser = isActivePremium,
                                        )
                                        .any {
                                            it is VaultAction.CopyTotpClick
                                        }
                                }
                                .map { it.id },
                        )
                    }
                }
            }
    }

    @Test
    fun `archiving should be offered for Premium accounts' items only with the notices hidden`() =
        runTest {
            setPremiumAccounts(OTHER_USER_ID)
            val combinedVault = createCombinedVault()
            MultiwardenArchive.arePremiumNoticesHidden = true
            combinedVault.setCombinedModeOn(isOn = true)

            combinedVault.vaultDataStateFlow.test {
                expectMostRecentItem()

                assertFalse(MultiwardenArchive.isOffered(ACTIVE_CIPHER_ID, isPremium = true))
                assertTrue(MultiwardenArchive.isOffered(OTHER_CIPHER_ID, isPremium = false))

                combinedVault.setCombinedModeOn(isOn = false)
                expectMostRecentItem()

                assertTrue(MultiwardenArchive.isOffered(ACTIVE_CIPHER_ID, isPremium = true))
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `getAuthCodesFlow should have the codes of Premium accounts only, labelled`() = runTest {
        setPremiumAccounts(OTHER_USER_ID)
        val combinedVault = createCombinedVault()
        combinedVault.setCombinedModeOn(isOn = true)

        combinedVault.getAuthCodesFlow().test {
            val codes = expectMostRecentItem().data.orEmpty()
            assertEquals(listOf(OTHER_CIPHER_ID), codes.map { it.id })
            assertEquals(listOf("mockUsername-2 · $OTHER_USER_ID"), codes.map { it.username })
            // Without this, the screen leaves the code out while the active account is free.
            assertTrue(codes.all { it.orgUsesTotp })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `getAuthCodesFlow should be the active account's while the vault is not combined`() =
        runTest {
            val codes = DataState.Loaded(emptyList<VerificationCodeItem>())
            every { vaultRepository.getAuthCodesFlow() } returns MutableStateFlow(codes)

            createCombinedVault().getAuthCodesFlow().test {
                assertEquals(codes, expectMostRecentItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `getValidTotpCipherIds should use each item's own account`() = runTest {
        setPremiumAccounts(OTHER_USER_ID)
        coEvery {
            vaultSdkSource.generateTotpForCipherListView(
                userId = OTHER_USER_ID,
                cipherListView = any(),
                time = Instant.EPOCH,
            )
        } returns Result.success(mockk())
        val combinedVault = createCombinedVault()
        combinedVault.setCombinedModeOn(isOn = true)

        combinedVault.vaultDataStateFlow.test {
            expectMostRecentItem()
            assertEquals(
                setOf(OTHER_CIPHER_ID),
                combinedVault.getValidTotpCipherIds(
                    isActivePremium = false,
                    time = Instant.EPOCH,
                ),
            )
        }
    }

    private fun setPremiumAccounts(vararg userIds: String) {
        mutableUserStateFlow.value = userState(
            account(ACTIVE_USER_ID, isVaultUnlocked = true, isPremium = ACTIVE_USER_ID in userIds),
            account(OTHER_USER_ID, isVaultUnlocked = true, isPremium = OTHER_USER_ID in userIds),
        )
    }

    @Test
    fun `an account without a master password should not have protected items`() = runTest {
        mutableUserStateFlow.value = userState(
            account(ACTIVE_USER_ID, isVaultUnlocked = true, hasMasterPassword = false),
            account(OTHER_USER_ID, isVaultUnlocked = true),
        )
        mutableVaultDataStateFlow.value = DataState.Loaded(
            ACTIVE_VAULT_DATA.withCiphers(PROTECTED_CIPHER),
        )
        setOtherCiphers(OTHER_CIPHER.copy(reprompt = CipherRepromptType.PASSWORD))
        val combinedVault = createCombinedVault()
        assertFalse(combinedVault.hasMasterPassword(isActive = false))
        combinedVault.setCombinedModeOn(isOn = true)

        combinedVault.vaultDataStateFlow.test {
            assertEquals(
                listOf(CipherRepromptType.NONE, CipherRepromptType.PASSWORD),
                expectMostRecentItem().ciphers.map { it.reprompt },
            )
            assertTrue(combinedVault.hasMasterPassword(isActive = false))
        }
    }

    @Test
    fun `each account's own policy should decide which cards are left out`() = runTest {
        every {
            policyManager.getUserPolicies(
                userId = OTHER_USER_ID,
                type = PolicyType.RESTRICTED_ITEM_TYPES,
            )
        } returns listOf(mockk { every { organizationId } returns "organization" })
        mutableVaultDataStateFlow.value = DataState.Loaded(
            ACTIVE_VAULT_DATA.withCiphers(card(number = 1)),
        )
        setOtherCiphers(card(number = 2), OTHER_CIPHER.copy(id = "login"))
        val combinedVault = createCombinedVault()
        assertEquals(listOf("id"), combinedVault.restrictionsLeft(organizationIds = listOf("id")))
        combinedVault.setCombinedModeOn(isOn = true)

        combinedVault.vaultDataStateFlow.test {
            assertEquals(
                listOf(ACTIVE_CIPHER_ID, "login"),
                expectMostRecentItem().ciphers.map { it.id },
            )
            assertEquals(
                emptyList<String>(),
                combinedVault.restrictionsLeft(organizationIds = listOf("id")),
            )
        }
    }

    @Test
    fun `icons should come from the server of the item's own account`() = runTest {
        val combinedVault = createCombinedVault()
        combinedVault.setCombinedModeOn(isOn = true)

        combinedVault.vaultDataStateFlow.test {
            expectMostRecentItem()
            assertEquals(
                Environment.Prod.Eu.baseIconUrl,
                MultiwardenIconServers.urlFor(itemId = OTHER_CIPHER_ID, baseIconUrl = "default"),
            )
            assertEquals(
                Environment.Prod.Us.baseIconUrl,
                MultiwardenIconServers.urlFor(itemId = ACTIVE_CIPHER_ID, baseIconUrl = "default"),
            )

            combinedVault.setCombinedModeOn(isOn = false)
            expectMostRecentItem()
            assertEquals(
                "default",
                MultiwardenIconServers.urlFor(itemId = OTHER_CIPHER_ID, baseIconUrl = "default"),
            )
        }
    }

    @Test
    fun `findFolder should find the account and the real name of a labelled folder`() = runTest {
        val combinedVault = createCombinedVault()
        combinedVault.setCombinedModeOn(isOn = true)

        combinedVault.vaultDataStateFlow.test {
            expectMostRecentItem()
            assertEquals(
                MultiwardenFolder(account = OTHER_ACCOUNT, name = "mockName-2"),
                combinedVault.findFolder(name = "$OTHER_USER_ID · mockName-2"),
            )
            assertEquals(
                MultiwardenFolder(account = ACTIVE_ACCOUNT, name = "mockName-1"),
                combinedVault.findFolder(name = "$ACTIVE_USER_ID · mockName-1"),
            )
            assertNull(combinedVault.findFolder(name = "mockName-1"))
        }
    }

    private fun setOtherCiphers(vararg ciphers: CipherListView) {
        coEvery {
            vaultSdkSource.decryptCipherListWithFailures(
                userId = OTHER_USER_ID,
                cipherList = emptyList(),
            )
        } returns Result.success(
            DecryptCipherListResult(successes = ciphers.toList(), failures = emptyList()),
        )
    }

    @Test
    fun `label should be the part of the email address before the at sign`() {
        assertEquals(OTHER_USER_ID, OTHER_ACCOUNT.label)
        assertEquals("Work", OTHER_ACCOUNT.copy(name = "Work").label)
    }
}

private const val ACTIVE_USER_ID = "active"
private const val OTHER_USER_ID = "other"
private const val ACTIVE_CIPHER_ID = "mockId-1"
private const val OTHER_CIPHER_ID = "mockId-2"
private val ACTIVE_ACCOUNT = MultiwardenAccount(
    userId = ACTIVE_USER_ID,
    email = "$ACTIVE_USER_ID@example.com",
    isPremium = false,
)
private val OTHER_ACCOUNT = MultiwardenAccount(
    userId = OTHER_USER_ID,
    email = "$OTHER_USER_ID@example.com",
    isPremium = false,
)
private val OTHER_CIPHER = createMockCipherListView(number = 2)
private const val OTHER_COLLECTION_ID = "mockId-3"
private val ACTIVE_SEND = createMockSendView(number = 5)
private val OTHER_SEND = createMockSendView(number = 6)
private val SHARED_COLLECTION = createMockCollectionView(number = 4)
private val OTHER_COLLECTION = createMockCollectionView(number = 3)
private val OTHER_FOLDER = createMockFolderView(number = 2)
private val ACTIVE_VAULT_DATA = VaultData(
    decryptCipherListResult = createMockDecryptCipherListResult(number = 1),
    collectionViewList = listOf(SHARED_COLLECTION),
    folderViewList = listOf(createMockFolderView(number = 1)),
    sendViewList = listOf(ACTIVE_SEND),
)

private val PROTECTED_CIPHER = createMockCipherListView(
    number = 1,
    reprompt = CipherRepromptType.PASSWORD,
)

private val DataState<VaultData>.ciphers: List<CipherListView>
    get() = data?.decryptCipherListResult?.successes.orEmpty()

private fun VaultData.withCiphers(vararg ciphers: CipherListView): VaultData = copy(
    decryptCipherListResult = decryptCipherListResult.copy(successes = ciphers.toList()),
)

private fun card(number: Int): CipherListView = createMockCipherListView(
    number = number,
    organizationId = null,
    type = CipherListViewType.Card(createMockCardListView(number = number)),
)

private fun verificationCodeItem(cipher: CipherListView) = VerificationCodeItem(
    code = "123456",
    periodSeconds = 30,
    timeLeftSeconds = 30,
    issueTime = 0,
    uriLoginViewList = null,
    id = cipher.id.orEmpty(),
    name = cipher.name,
    username = cipher.login?.username,
    hasPasswordReprompt = false,
    orgUsesTotp = cipher.organizationUseTotp,
)

private fun userState(vararg accounts: UserState.Account): UserState = mockk {
    every { activeUserId } returns ACTIVE_USER_ID
    every { this@mockk.accounts } returns accounts.toList()
}

private fun account(
    userId: String,
    isVaultUnlocked: Boolean,
    isPremium: Boolean = false,
    hasMasterPassword: Boolean = true,
): UserState.Account = mockk {
    every { this@mockk.userId } returns userId
    every { email } returns "$userId@example.com"
    every { multiwardenLabel } returns "$userId@example.com"
    every { multiwardenName } returns null
    every { this@mockk.isVaultUnlocked } returns isVaultUnlocked
    every { isLoggedIn } returns true
    every { this@mockk.isPremium } returns isPremium
    every { this@mockk.hasMasterPassword } returns hasMasterPassword
    every { environment } returns
        if (userId == OTHER_USER_ID) Environment.Prod.Eu else Environment.Prod.Us
}
