package id.nggr.hourboost.steam.session

import id.nggr.hourboost.steam.idle.IdlePhase

/** The light next to the title. */
enum class Indicator {
    /** Red: no game is being idled. */
    STOPPED,

    /** Yellow: a connection is being made, or idling waits for something. */
    WAITING,

    /** Green: Steam counts the selected games as being played. */
    RUNNING,
}

val SteamState.indicator: Indicator
    get() = when {
        idle.phase == IdlePhase.RUNNING -> Indicator.RUNNING
        idle.isRequested -> Indicator.WAITING
        status == ConnectionStatus.ONLINE ||
            status == ConnectionStatus.OFFLINE ||
            status == ConnectionStatus.SIGNED_OUT -> Indicator.STOPPED

        else -> Indicator.WAITING
    }
