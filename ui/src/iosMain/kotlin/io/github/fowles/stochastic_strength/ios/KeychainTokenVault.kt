package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.domain.strava.StoredTokens
import io.github.fowles.stochastic_strength.domain.strava.TokenVault
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Strava's tokens in the Keychain: one generic-password item holding the three fields as JSON.
 * Readable after first unlock, so an export that finishes while the phone is locked can refresh,
 * but never migrated to another device or a backup — device-bound, parity with Android's Tink
 * keys (`AndroidKeystore`). An unreadable or malformed item reads as logged out, like Tink's
 * decrypt failure on Android.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class KeychainTokenVault(private val service: String = DEFAULT_SERVICE) : TokenVault {

    override fun save(accessToken: String, refreshToken: String, expiresAt: Long) {
        val json = buildJsonObject {
            put(ACCESS, accessToken)
            put(REFRESH, refreshToken)
            put(EXPIRES, expiresAt)
        }.toString()
        @Suppress("CAST_NEVER_SUCCEEDS")
        val data = requireNotNull((json as NSString).dataUsingEncoding(NSUTF8StringEncoding))
        clear()
        val status = withQuery(data = data) { SecItemAdd(it, null) }
        check(status == errSecSuccess) { "Keychain add failed: $status" }
    }

    override fun load(): StoredTokens {
        val json = memScoped {
            val result = alloc<CFTypeRefVar>()
            val status = withQuery(returnData = true) { SecItemCopyMatching(it, result.ptr) }
            if (status != errSecSuccess) return@memScoped null
            val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
            NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
        } ?: return LOGGED_OUT
        return decodeStoredTokens(json)
    }

    override fun clear() {
        withQuery { SecItemDelete(it) }
    }

    /** A query for this vault's one item, released after [block]; [data] marks an add. */
    private inline fun <T> withQuery(data: NSData? = null, returnData: Boolean = false, block: (CFDictionaryRef?) -> T): T {
        val query = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val serviceRef = CFBridgingRetain(service)
        val accountRef = CFBridgingRetain(ACCOUNT)
        val dataRef = data?.let { CFBridgingRetain(it) }
        try {
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, serviceRef)
            CFDictionaryAddValue(query, kSecAttrAccount, accountRef)
            if (dataRef != null) {
                CFDictionaryAddValue(query, kSecValueData, dataRef)
                CFDictionaryAddValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            }
            if (returnData) {
                CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
                CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
            }
            return block(query)
        } finally {
            CFRelease(serviceRef)
            CFRelease(accountRef)
            dataRef?.let { CFRelease(it) }
            CFRelease(query)
        }
    }

    companion object {
        const val DEFAULT_SERVICE = "io.github.fowles.stochastic_strength.strava"
        private const val ACCOUNT = "tokens"
    }
}

private const val ACCESS = "accessToken"
private const val REFRESH = "refreshToken"
private const val EXPIRES = "expiresAt"
private val LOGGED_OUT = StoredTokens(null, null, 0L)

/**
 * The pure decode step, factored out so it can be unit-tested on its own: the Keychain isn't
 * reachable from the unsigned K/N test executable (see [KeychainTokenVault]'s kdoc). Any failure
 * to parse or to read a field as the expected primitive type reads as logged out, same as a
 * missing item.
 */
internal fun decodeStoredTokens(json: String): StoredTokens = runCatching {
    val obj = Json.parseToJsonElement(json).jsonObject
    StoredTokens(
        accessToken = obj[ACCESS]?.jsonPrimitive?.contentOrNull,
        refreshToken = obj[REFRESH]?.jsonPrimitive?.contentOrNull,
        expiresAt = obj[EXPIRES]?.jsonPrimitive?.longOrNull ?: 0L,
    )
}.getOrDefault(LOGGED_OUT)
