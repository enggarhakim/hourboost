package id.nggr.hourboost.util

import java.util.Locale

object Durations {
    /** Hours are not wrapped at 24, so a long session reads as 30:00:00. */
    fun clock(millis: Long): String {
        val total = millis.coerceAtLeast(0L) / 1000
        return String.format(Locale.ROOT, "%02d:%02d:%02d", total / 3600, total / 60 % 60, total % 60)
    }

    /** Playtime the way Steam shows it: minutes below an hour, then hours with one decimal. */
    fun playtime(minutes: Int): String = when {
        minutes <= 0 -> "0 min"
        minutes < 60 -> "$minutes min"
        minutes < 100 * 60 -> String.format(Locale.ROOT, "%.1f h", minutes / 60.0)
        else -> String.format(Locale.US, "%,d h", minutes / 60)
    }
}
