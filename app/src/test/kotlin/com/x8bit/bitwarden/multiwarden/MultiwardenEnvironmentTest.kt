package com.x8bit.bitwarden.multiwarden

import com.bitwarden.core.data.manager.dispatcher.FakeDispatcherManager
import com.bitwarden.data.datasource.disk.model.EnvironmentUrlDataJson
import com.bitwarden.data.repository.model.Environment
import com.x8bit.bitwarden.data.auth.datasource.disk.model.AccountJson
import com.x8bit.bitwarden.data.auth.datasource.disk.model.UserStateJson
import com.x8bit.bitwarden.data.auth.datasource.disk.util.FakeAuthDiskSource
import com.x8bit.bitwarden.data.platform.datasource.disk.FakeEnvironmentDiskSource
import com.x8bit.bitwarden.data.platform.repository.EnvironmentRepository
import com.x8bit.bitwarden.data.platform.repository.EnvironmentRepositoryImpl
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MultiwardenEnvironmentTest {

    private val fakeEnvironmentDiskSource = FakeEnvironmentDiskSource()
    private val fakeAuthDiskSource = FakeAuthDiskSource()

    private val repository: EnvironmentRepository = EnvironmentRepositoryImpl(
        environmentDiskSource = fakeEnvironmentDiskSource,
        authDiskSource = fakeAuthDiskSource,
        dispatcherManager = FakeDispatcherManager(),
    )

    @Test
    fun `a user state write for the same server keeps the server picked for a new account`() {
        repository.initialize()
        fakeAuthDiskSource.userState = userState(EnvironmentUrlDataJson.DEFAULT_EU)
        assertEquals(Environment.Prod.Eu, repository.environment)

        // Adding an account: the person picks bitwarden.com.
        repository.environment = Environment.Prod.Us

        // A sync or token refresh of the active account writes the user state again.
        fakeAuthDiskSource.userState = userState(EnvironmentUrlDataJson.DEFAULT_EU)
        assertEquals(Environment.Prod.Us, repository.environment)
    }

    @Test
    fun `a new server for the active account still updates the environment`() {
        repository.initialize()
        fakeAuthDiskSource.userState = userState(EnvironmentUrlDataJson.DEFAULT_EU)
        assertEquals(Environment.Prod.Eu, repository.environment)

        fakeAuthDiskSource.userState = userState(EnvironmentUrlDataJson.DEFAULT_US)
        assertEquals(Environment.Prod.Us, repository.environment)
    }

    private fun userState(environment: EnvironmentUrlDataJson): UserStateJson =
        UserStateJson(
            activeUserId = "activeUserId",
            accounts = mapOf(
                "activeUserId" to AccountJson(
                    profile = mockk(),
                    tokens = mockk(),
                    settings = AccountJson.Settings(environmentUrlData = environment),
                ),
            ),
        )
}
