package id.nggr.hourboost.util

import android.os.SystemClock

object SystemClocks : Clock {
    override fun monotonicMillis() = SystemClock.elapsedRealtime()
    override fun wallMillis() = System.currentTimeMillis()
}
