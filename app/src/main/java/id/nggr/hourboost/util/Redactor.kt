package id.nggr.hourboost.util

/** Removes anything that could identify or open an account from text before it is logged. */
class Redactor {
    private val secrets = LinkedHashSet<String>()

    /** Registers an exact value, such as the account name, that must never appear in a log. */
    @Synchronized
    fun protect(value: String?) {
        if (value != null && value.length >= 3) secrets += value
    }

    @Synchronized
    fun forgetAll() = secrets.clear()

    @Synchronized
    fun clean(text: String): String {
        var result = text
        for (secret in secrets.sortedByDescending { it.length }) {
            result = result.replace(secret, MASK, ignoreCase = true)
        }
        for (pattern in PATTERNS) result = pattern.replace(result, MASK)
        return result
    }

    private companion object {
        const val MASK = "[redacted]"
        val PATTERNS = listOf(
            Regex("eyJ[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+){0,2}"), // JSON Web Tokens
            Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"), // mail addresses
            Regex("\\b7656\\d{13}\\b"), // SteamID64
            Regex("\\[U:1:\\d+]"), // SteamID3
            Regex("\\bSTEAM_\\d:\\d:\\d+\\b"), // SteamID2
            Regex("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b"), // IPv4 addresses
            Regex("[A-Za-z0-9+/_-]{32,}={0,2}"), // other long opaque values
        )
    }
}
