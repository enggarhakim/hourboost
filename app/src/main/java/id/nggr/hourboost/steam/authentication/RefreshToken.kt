package id.nggr.hourboost.steam.authentication

import java.util.Base64

/** Reads the expiry of a Steam refresh token, which is a JSON Web Token. */
object RefreshToken {

    private val EXPIRY = Regex("\"exp\"\\s*:\\s*(\\d+)")

    /** Unix time in seconds, or null when the token cannot be read. */
    fun expiresAt(token: String): Long? {
        val payload = token.split('.').getOrNull(1) ?: return null
        val json = try {
            String(Base64.getUrlDecoder().decode(payload.trimEnd('=')), Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return EXPIRY.find(json)?.groupValues?.get(1)?.toLongOrNull()
    }

    fun isExpired(token: String, nowSeconds: Long): Boolean =
        expiresAt(token)?.let { it <= nowSeconds } ?: false

    fun shouldRenew(token: String, nowSeconds: Long): Boolean =
        expiresAt(token)?.let { it - nowSeconds < RENEWAL_WINDOW_SECONDS } ?: false

    private const val RENEWAL_WINDOW_SECONDS = 30L * 24 * 60 * 60
}
