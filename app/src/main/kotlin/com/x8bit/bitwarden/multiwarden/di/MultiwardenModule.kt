package com.x8bit.bitwarden.multiwarden.di

import android.content.SharedPreferences
import com.bitwarden.core.data.manager.dispatcher.DispatcherManager
import com.bitwarden.data.datasource.disk.di.UnencryptedPreferences
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.vault.datasource.disk.VaultDiskSource
import com.x8bit.bitwarden.data.vault.datasource.sdk.VaultSdkSource
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.multiwarden.MultiAccountVault
import com.x8bit.bitwarden.multiwarden.MultiAccountVaultImpl
import com.x8bit.bitwarden.multiwarden.MultiwardenAccountSession
import com.x8bit.bitwarden.multiwarden.MultiwardenActiveAccount
import com.x8bit.bitwarden.multiwarden.MultiwardenActiveAccountImpl
import com.x8bit.bitwarden.multiwarden.MultiwardenCombinedVault
import com.x8bit.bitwarden.multiwarden.MultiwardenCombinedVaultImpl
import com.x8bit.bitwarden.multiwarden.MultiwardenSettings
import com.x8bit.bitwarden.multiwarden.MultiwardenSettingsImpl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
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
    ): MultiwardenCombinedVault =
        MultiwardenCombinedVaultImpl(
            authRepository = authRepository,
            vaultRepository = vaultRepository,
            vaultDiskSource = vaultDiskSource,
            vaultSdkSource = vaultSdkSource,
            sharedPreferences = sharedPreferences,
            dispatcherManager = dispatcherManager,
            session = session,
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
    ): MultiwardenActiveAccount =
        MultiwardenActiveAccountImpl(
            authRepository = authRepository,
            multiAccountVault = multiAccountVault,
            combinedVault = combinedVault,
            session = session,
            vaultDiskSource = vaultDiskSource,
            sharedPreferences = sharedPreferences,
        )

    @Provides
    @Singleton
    fun providesMultiwardenSettings(
        @UnencryptedPreferences sharedPreferences: SharedPreferences,
    ): MultiwardenSettings = MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)
}
