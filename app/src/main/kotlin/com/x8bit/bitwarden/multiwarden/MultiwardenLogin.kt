package com.x8bit.bitwarden.multiwarden

import com.bitwarden.data.repository.model.Environment
import com.bitwarden.data.repository.util.baseIdentityUrl
import com.x8bit.bitwarden.data.platform.repository.EnvironmentRepository
import java.net.URI

/**
 * Makes the password login go to the server the login screen shows, with a clean email address,
 * and says in a failed login which server answered.
 *
 * With several accounts on different servers, the current server can change while the login
 * screen is open (for example when the active account syncs). The login screen reads its server
 * once, so it could say bitwarden.com while the password went elsewhere. Android keyboards also
 * add a space after a suggested word, and a space around the email address changes the password
 * hash, so the server answers "Username or password is incorrect".
 */
object MultiwardenLogin {

    /**
     * The email address as it should be sent: without spaces around it.
     */
    fun email(input: String): String = input.trim()

    /**
     * Sets the current server back to [shownServer] if it changed since the login screen opened.
     */
    fun useShownServer(environmentRepository: EnvironmentRepository, shownServer: Environment) {
        if (environmentRepository.environment != shownServer) {
            environmentRepository.environment = shownServer
        }
    }

    /**
     * The error message of a failed login followed by the server that answered, such as
     * "Username or password is incorrect. Try again. (identity.bitwarden.com)".
     */
    fun errorWithServer(message: String, server: Environment): String {
        val identityUrl = server.baseIdentityUrl
        val host = runCatching { URI(identityUrl).host }.getOrNull() ?: identityUrl
        return "$message ($host)"
    }
}
