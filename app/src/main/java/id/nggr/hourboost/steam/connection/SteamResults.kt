package id.nggr.hourboost.steam.connection

import id.nggr.hourboost.steam.LogOffReason
import id.nggr.hourboost.steam.LogOnFailure
import id.nggr.hourboost.steam.SignInError
import `in`.dragonbra.javasteam.enums.EResult

/** Translates Steam result codes into the few cases that the app treats differently. */
internal object SteamResults {

    fun signInError(result: EResult?): SignInError = when (result) {
        EResult.InvalidPassword,
        EResult.InvalidName,
        EResult.AccountNotFound,
        EResult.IllegalPassword,
        -> SignInError.WRONG_CREDENTIALS

        EResult.RateLimitExceeded,
        EResult.AccountLoginDeniedThrottle,
        EResult.LimitExceeded,
        -> SignInError.RATE_LIMITED

        EResult.Expired,
        EResult.FileNotFound,
        EResult.AccessDenied,
        EResult.ExpiredLoginAuthCode,
        -> SignInError.GUARD_EXPIRED

        EResult.AccountDisabled,
        EResult.AccountLockedDown,
        EResult.Banned,
        EResult.Suspended,
        -> SignInError.ACCOUNT_DISABLED

        EResult.NoConnection,
        EResult.Timeout,
        EResult.ConnectFailed,
        -> SignInError.CONNECTION

        EResult.ServiceUnavailable,
        EResult.TryAnotherCM,
        EResult.Busy,
        -> SignInError.STEAM_UNAVAILABLE

        else -> SignInError.UNKNOWN
    }

    fun logOnFailure(result: EResult): LogOnFailure = when (result) {
        EResult.InvalidPassword,
        EResult.AccessDenied,
        EResult.Expired,
        EResult.Revoked,
        EResult.InvalidSignature,
        EResult.AccountLogonDenied,
        EResult.AccountLoginDeniedNeedTwoFactor,
        -> LogOnFailure.SESSION_INVALID

        EResult.RateLimitExceeded,
        EResult.AccountLoginDeniedThrottle,
        -> LogOnFailure.RATE_LIMITED

        EResult.AccountDisabled,
        EResult.AccountLockedDown,
        -> LogOnFailure.ACCOUNT_DISABLED

        // The results that ArchiSteamFarm answers with a plain reconnect.
        EResult.NoConnection,
        EResult.Fail,
        EResult.Timeout,
        EResult.ServiceUnavailable,
        EResult.TryAnotherCM,
        EResult.Busy,
        EResult.Pending,
        EResult.IOFailure,
        EResult.RemoteDisconnect,
        EResult.RemoteCallFailed,
        EResult.ConnectFailed,
        EResult.HandshakeFailed,
        EResult.UnexpectedError,
        -> LogOnFailure.TEMPORARY

        else -> LogOnFailure.UNEXPECTED
    }

    fun logOffReason(result: EResult): LogOffReason = when (result) {
        EResult.LoggedInElsewhere -> LogOffReason.PLAYING_ELSEWHERE
        EResult.LogonSessionReplaced -> LogOffReason.SESSION_REPLACED
        else -> LogOffReason.OTHER
    }
}
