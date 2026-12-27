package com.x8bit.bitwarden.multiwarden.di

import android.content.SharedPreferences
import com.bitwarden.core.data.manager.dispatcher.DispatcherManager
import com.bitwarden.data.datasource.disk.di.UnencryptedPreferences
import com.bitwarden.data.manager.file.FileManager
import com.bitwarden.network.service.CiphersService
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.platform.manager.PolicyManager
import com.x8bit.bitwarden.data.platform.manager.ResourceCacheManager
import com.x8bit.bitwarden.data.platform.repository.EnvironmentRepository
import com.x8bit.bitwarden.data.vault.datasource.disk.VaultDiskSource
import com.x8bit.bitwarden.data.vault.datasource.sdk.VaultSdkSource
import com.x8bit.bitwarden.data.vault.manager.TotpCodeManager
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.multiwarden.MultiAccountVault
import com.x8bit.bitwarden.multiwarden.MultiAccountVaultImpl
import com.x8bit.bitwarden.multiwarden.MultiwardenAccountSession
import com.x8bit.bitwarden.multiwarden.MultiwardenActiveAccount
import com.x8bit.bitwarden.multiwarden.MultiwardenActiveAccountImpl
import com.x8bit.bitwarden.multiwarden.MultiwardenAutofillAccounts
import com.x8bit.bitwarden.multiwarden.MultiwardenCombinedVault
import com.x8bit.bitwarden.multiwarden.MultiwardenCombinedVaultImpl
import com.x8bit.bitwarden.multiwarden.MultiwardenHealthChecker
import com.x8bit.bitwarden.multiwarden.MultiwardenLastUsed
import com.x8bit.bitwarden.multiwarden.MultiwardenSaveAccounts
import com.x8bit.bitwarden.multiwarden.MultiwardenSettings
import com.x8bit.bitwarden.multiwarden.MultiwardenSettingsImpl
import com.x8bit.bitwarden.multiwarden.MultiwardenTidyVault
import com.x8bit.bitwarden.multiwarden.MultiwardenTransfer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import java.time.Clock
import javax.inject.Singleton

/**
 * Multiwarden: provides Multiwarden's own dependencies.
 */
@Module
@InstallIn(SingletonComponent::class)
object MultiwardenModule {

    @Provides
    @Singleton
    fun providesMultiAccountVault(
        authRepository: AuthRepository,
        vaultDiskSource: VaultDiskSource,
        vaultSdkSource: VaultSdkSource,
    ): MultiAccountVault =
        MultiAccountVaultImpl(
            authRepository = authRepository,
            vaultDiskSource = vaultDiskSource,
            vaultSdkSource = vaultSdkSource,
        )

    @Provides
    @Singleton
    fun providesMultiwardenCombinedVault(
        authRepository: AuthRepository,
        vaultRepository: VaultRepository,
        vaultDiskSource: VaultDiskSource,
        vaultSdkSource: VaultSdkSource,
        @UnencryptedPreferences sharedPreferences: SharedPreferences,
        dispatcherManager: DispatcherManager,
        session: MultiwardenAccountSession,
        settings: MultiwardenSettings,
        lastUsed: MultiwardenLastUsed,
        totpCodeManager: TotpCodeManager,
        policyManager: PolicyManager,
    ): MultiwardenCombinedVault =
        MultiwardenCombinedVaultImpl(
            authRepository = authRepository,
            vaultRepository = vaultRepository,
            vaultDiskSource = vaultDiskSource,
            vaultSdkSource = vaultSdkSource,
            sharedPreferences = sharedPreferences,
            dispatcherManager = dispatcherManager,
            session = session,
            settings = settings,
            lastUsed = lastUsed,
            totpCodeManager = totpCodeManager,
            policyManager = policyManager,
        )

    @Provides
    @Singleton
    fun providesMultiwardenActiveAccount(
        authRepository: AuthRepository,
        multiAccountVault: MultiAccountVault,
        combinedVault: MultiwardenCombinedVault,
        session: MultiwardenAccountSession,
        vaultDiskSource: VaultDiskSource,
        @UnencryptedPreferences sharedPreferences: SharedPreferences,
        saveAccounts: MultiwardenSaveAccounts,
        environmentRepository: EnvironmentRepository,
    ): MultiwardenActiveAccount =
        MultiwardenActiveAccountImpl(
            authRepository = authRepository,
            multiAccountVault = multiAccountVault,
            combinedVault = combinedVault,
            session = session,
            vaultDiskSource = vaultDiskSource,
            sharedPreferences = sharedPreferences,
            saveAccounts = saveAccounts,
            environmentRepository = environmentRepository,
        )

    @Provides
    @Singleton
    fun providesMultiwardenSaveAccounts(
        settings: MultiwardenSettings,
        resourceCacheManager: ResourceCacheManager,
        @UnencryptedPreferences sharedPreferences: SharedPreferences,
        json: Json,
    ): MultiwardenSaveAccounts =
        MultiwardenSaveAccounts(
            settings = settings,
            resourceCacheManager = resourceCacheManager,
            sharedPreferences = sharedPreferences,
            json = json,
        )

    @Provides
    @Singleton
    fun providesMultiwardenAutofillAccounts(
        authRepository: AuthRepository,
        settings: MultiwardenSettings,
        saveAccounts: MultiwardenSaveAccounts,
    ): MultiwardenAutofillAccounts =
        MultiwardenAutofillAccounts(
            authRepository = authRepository,
            settings = settings,
            saveAccounts = saveAccounts,
        )

    @Provides
    @Singleton
    fun providesMultiwardenTransfer(
        authRepository: AuthRepository,
        vaultRepository: VaultRepository,
        ciphersService: CiphersService,
        vaultSdkSource: VaultSdkSource,
        fileManager: FileManager,
        policyManager: PolicyManager,
        environmentRepository: EnvironmentRepository,
        activeAccount: MultiwardenActiveAccount,
        dispatcherManager: DispatcherManager,
    ): MultiwardenTransfer =
        MultiwardenTransfer(
            authRepository = authRepository,
            vaultRepository = vaultRepository,
            ciphersService = ciphersService,
            vaultSdkSource = vaultSdkSource,
            fileManager = fileManager,
            policyManager = policyManager,
            environmentRepository = environmentRepository,
            activeAccount = activeAccount,
            dispatcherManager = dispatcherManager,
        )

    @Provides
    @Singleton
    fun providesMultiwardenTidyVault(
        authRepository: AuthRepository,
        vaultRepository: VaultRepository,
        vaultDiskSource: VaultDiskSource,
        vaultSdkSource: VaultSdkSource,
        ciphersService: CiphersService,
        environmentRepository: EnvironmentRepository,
        activeAccount: MultiwardenActiveAccount,
        dispatcherManager: DispatcherManager,
    ): MultiwardenTidyVault =
        MultiwardenTidyVault(
            authRepository = authRepository,
            vaultRepository = vaultRepository,
            vaultDiskSource = vaultDiskSource,
            vaultSdkSource = vaultSdkSource,
            ciphersService = ciphersService,
            environmentRepository = environmentRepository,
            activeAccount = activeAccount,
            dispatcherManager = dispatcherManager,
        )

    @Provides
    @Singleton
    fun providesMultiwardenHealthChecker(
        authRepository: AuthRepository,
        dispatcherManager: DispatcherManager,
    ): MultiwardenHealthChecker =
        MultiwardenHealthChecker(
            authRepository = authRepository,
            dispatcherManager = dispatcherManager,
        )

    @Provides
    @Singleton
    fun providesMultiwardenLastUsed(
        clock: Clock,
        @UnencryptedPreferences sharedPreferences: SharedPreferences,
        json: Json,
    ): MultiwardenLastUsed =
        MultiwardenLastUsed(clock = clock, sharedPreferences = sharedPreferences, json = json)

    @Provides
    @Singleton
    fun providesMultiwardenSettings(
        @UnencryptedPreferences sharedPreferences: SharedPreferences,
    ): MultiwardenSettings = MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)
}
