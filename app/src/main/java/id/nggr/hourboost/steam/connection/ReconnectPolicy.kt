package id.nggr.hourboost.steam.connection

import kotlin.random.Random

/** Exponential backoff with jitter, so that many clients do not return at the same moment. */
class ReconnectPolicy(
    private val initialDelayMillis: Long = 2_000L,
    private val maxDelayMillis: Long = 5 * 60_000L,
    private val jitter: Double = 0.2,
    private val random: Random = Random.Default,
) {
    fun delayFor(failures: Int): Long {
        val exponent = failures.coerceIn(0, 20)
        val base = (initialDelayMillis shl exponent).coerceAtMost(maxDelayMillis)
        val spread = (base * jitter * (random.nextDouble() * 2 - 1)).toLong()
        return (base + spread).coerceIn(initialDelayMillis / 2, maxDelayMillis)
    }

    companion object {
        /** Steam lifts its sign-in rate limit after about 20 minutes. Waiting less extends it. */
        const val RATE_LIMIT_COOLDOWN_MILLIS = 25 * 60_000L
    }
}
