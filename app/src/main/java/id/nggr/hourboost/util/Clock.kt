package id.nggr.hourboost.util

interface Clock {
    /** Milliseconds that keep counting during deep sleep and never jump. */
    fun monotonicMillis(): Long
    fun wallMillis(): Long
}
