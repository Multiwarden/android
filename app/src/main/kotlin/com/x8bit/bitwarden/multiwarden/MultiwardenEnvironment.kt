package com.x8bit.bitwarden.multiwarden

import com.bitwarden.data.datasource.disk.model.EnvironmentUrlDataJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Keeps the server picked for a new account while another account is active.
 *
 * Bitwarden's `EnvironmentRepositoryImpl` sets the current server to the active account's
 * server every time the stored user state is written. That happens on every sync and token
 * refresh of the active account, also while another account is being added. With a
 * self-hosted account active, picking bitwarden.com for a new account could then be undone
 * between the email and password screens: the password screen still said bitwarden.com, but
 * the login went to the self-hosted server, which answers "Username or password is
 * incorrect".
 *
 * Only a change of the active account's server is passed on. Leaving the add-account flow
 * restores the active account's server explicitly (`AuthRepositoryImpl.switchAccount`), and a
 * new active account with another server still comes through.
 */
fun Flow<EnvironmentUrlDataJson>.multiwardenOnlyServerChanges(): Flow<EnvironmentUrlDataJson> =
    distinctUntilChanged()
