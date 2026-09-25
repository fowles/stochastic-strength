package io.github.fowles.stochastic_strength.domain.strava

import io.github.fowles.stochastic_strength.util.nowMs

/** Token rules on top of a platform [TokenVault]: an access token is only "valid" with >60 s left. */
class StravaTokenStore(private val vault: TokenVault) {
    fun saveTokens(accessToken: String, refreshToken: String, expiresAt: Long) =
        vault.save(accessToken, refreshToken, expiresAt)

    fun getAccessToken(): String? = vault.load().accessToken
    fun getRefreshToken(): String? = vault.load().refreshToken

    fun getValidAccessToken(): String? {
        val stored = vault.load()
        val token = stored.accessToken?.takeIf { it.isNotEmpty() } ?: return null
        return if (stored.expiresAt > nowMs() / 1000 + 60) token else null
    }

    fun isAuthenticated(): Boolean = !getRefreshToken().isNullOrEmpty()

    fun clearTokens() = vault.clear()
}
