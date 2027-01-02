package id.nggr.hourboost.ui.components

import androidx.annotation.StringRes
import id.nggr.hourboost.R
import id.nggr.hourboost.data.model.Accent
import id.nggr.hourboost.data.model.SortOrder
import id.nggr.hourboost.data.model.ThemeMode
import id.nggr.hourboost.steam.SignInError
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.Indicator
import id.nggr.hourboost.steam.session.Notice

@StringRes
fun statusText(status: ConnectionStatus): Int = when (status) {
    ConnectionStatus.LOADING -> R.string.status_loading
    ConnectionStatus.SIGNED_OUT -> R.string.status_signed_out
    ConnectionStatus.SIGNING_IN -> R.string.status_signing_in
    ConnectionStatus.OFFLINE -> R.string.status_offline
    ConnectionStatus.WAITING_FOR_NETWORK -> R.string.status_no_network
    ConnectionStatus.CONNECTING -> R.string.status_connecting
    ConnectionStatus.RECONNECTING -> R.string.status_reconnecting
    ConnectionStatus.COOLING_DOWN -> R.string.status_cooling_down
    ConnectionStatus.ONLINE -> R.string.status_online
}

@StringRes
fun noticeText(notice: Notice): Int = when (notice) {
    Notice.IDLE_LIMIT_REACHED -> R.string.notice_limit
    Notice.TARGET_REACHED -> R.string.notice_target
    Notice.SESSION_EXPIRED -> R.string.notice_expired
    Notice.SESSION_REPLACED -> R.string.notice_replaced
    Notice.CONNECTION_LOST -> R.string.notice_connection_lost
    Notice.ACCOUNT_DISABLED -> R.string.notice_account_disabled
    Notice.LIBRARY_FAILED -> R.string.notice_library_failed
    Notice.LOGON_REFUSED -> R.string.notice_logon_refused
}

@StringRes
fun signInErrorText(error: SignInError): Int = when (error) {
    SignInError.WRONG_CREDENTIALS -> R.string.error_credentials
    SignInError.RATE_LIMITED -> R.string.error_rate_limited
    SignInError.GUARD_EXPIRED -> R.string.error_guard_expired
    SignInError.GUARD_UNSUPPORTED -> R.string.error_guard_unsupported
    SignInError.ACCOUNT_DISABLED -> R.string.notice_account_disabled
    SignInError.CONNECTION -> R.string.error_connection
    SignInError.STEAM_UNAVAILABLE -> R.string.error_unavailable
    SignInError.CANCELLED -> R.string.error_unknown
    SignInError.UNKNOWN -> R.string.error_unknown
}

@StringRes
fun indicatorText(indicator: Indicator): Int = when (indicator) {
    Indicator.STOPPED -> R.string.light_stopped
    Indicator.WAITING -> R.string.light_waiting
    Indicator.RUNNING -> R.string.light_running
}

@StringRes
fun sortText(order: SortOrder): Int = when (order) {
    SortOrder.TITLE -> R.string.sort_title
    SortOrder.PLAYTIME -> R.string.sort_playtime
    SortOrder.RECENTLY_PLAYED -> R.string.sort_recent
    SortOrder.RECENTLY_ADDED -> R.string.sort_added
    SortOrder.FREE -> R.string.sort_free
    SortOrder.PAID -> R.string.sort_paid
}

@StringRes
fun themeText(mode: ThemeMode): Int = when (mode) {
    ThemeMode.OLED -> R.string.theme_oled
    ThemeMode.DARK -> R.string.theme_dark
    ThemeMode.LIGHT -> R.string.theme_light
}

@StringRes
fun accentText(accent: Accent): Int = when (accent) {
    Accent.RED -> R.string.accent_red
    Accent.BLUE -> R.string.accent_blue
    Accent.GREEN -> R.string.accent_green
    Accent.AMBER -> R.string.accent_amber
    Accent.PINK -> R.string.accent_pink
    Accent.VIOLET -> R.string.accent_violet
    Accent.MONO -> R.string.accent_mono
}
