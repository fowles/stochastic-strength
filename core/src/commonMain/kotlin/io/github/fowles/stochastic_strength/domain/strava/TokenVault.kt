package io.github.fowles.stochastic_strength.domain.strava

/** Strava's OAuth tokens as stored; a field that can't be decrypted reads as null (= logged out). */
data class StoredTokens(val accessToken: String?, val refreshToken: String?, val expiresAt: Long)

/** Where the tokens live between launches, encrypted at rest: Tink on Android, the Keychain on iOS. */
interface TokenVault {
    fun save(accessToken: String, refreshToken: String, expiresAt: Long)
    fun load(): StoredTokens
    fun clear()
}
