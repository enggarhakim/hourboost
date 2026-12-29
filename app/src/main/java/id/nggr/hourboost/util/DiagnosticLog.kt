package id.nggr.hourboost.util

import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * A short in-memory log for troubleshooting. Entries are redacted before they are kept, nothing
 * is written to disk or logcat, and the content is gone when the process ends.
 */
class DiagnosticLog(
    private val redactor: Redactor,
    private val clock: Clock,
    private val capacity: Int = 400,
) {
    private val lines = ArrayDeque<String>()

    fun add(tag: String, message: String) {
        val time = Instant.ofEpochMilli(clock.wallMillis()).truncatedTo(ChronoUnit.SECONDS)
        val line = "$time $tag: ${redactor.clean(message)}"
        synchronized(lines) {
            if (lines.size == capacity) lines.removeFirst()
            lines.addLast(line)
        }
    }

    /** Cleans the text once more, because a secret may have been registered after it was logged. */
    fun export(): String = redactor.clean(synchronized(lines) { lines.joinToString("\n") })

    fun clear() = synchronized(lines) { lines.clear() }
}
