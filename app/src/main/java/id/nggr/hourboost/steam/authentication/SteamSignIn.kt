package id.nggr.hourboost.steam.authentication

import id.nggr.hourboost.steam.GuardChallenge
import id.nggr.hourboost.steam.GuardPrompt
import id.nggr.hourboost.steam.SignInError
import id.nggr.hourboost.steam.SignInException
import id.nggr.hourboost.steam.SignInRequest
import id.nggr.hourboost.steam.SignInTokens
import id.nggr.hourboost.steam.connection.SteamResults
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.EAuthSessionGuardType
import `in`.dragonbra.javasteam.steam.authentication.AuthPollResult
import `in`.dragonbra.javasteam.steam.authentication.AuthSession
import `in`.dragonbra.javasteam.steam.authentication.AuthSessionDetails
import `in`.dragonbra.javasteam.steam.authentication.AuthenticationException
import `in`.dragonbra.javasteam.steam.authentication.CredentialsAuthSession
import `in`.dragonbra.javasteam.steam.authentication.IChallengeUrlChanged
import `in`.dragonbra.javasteam.steam.steamclient.SteamClient
import `in`.dragonbra.javasteam.steam.steamclient.AsyncJobFailedException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch

/**
 * Signs in with a password through Steam's authentication session service, the flow that the
 * official clients use. JavaSteam encrypts the password with a public key issued by Steam.
 */
internal class SteamSignIn(private val client: SteamClient) {

    suspend fun run(request: SignInRequest, prompt: GuardPrompt): SignInTokens = translatingErrors {
        val details = AuthSessionDetails().apply {
            username = request.username
            password = request.password
            persistentSession = request.rememberSession
            guardData = request.guardData
        }
        val session = client.authentication.beginAuthSessionViaCredentials(details).await()
        details.password = null
        resolveGuard(session, prompt).toTokens()
    }

    /** The QR code stands for an address of Steam. Whoever opens it in the Steam app can approve. */
    suspend fun runWithQr(show: (url: String) -> Unit): SignInTokens = translatingErrors {
        val session = client.authentication.beginAuthSessionViaQR(AuthSessionDetails()).await()
        show(session.challengeUrl)
        session.challengeUrlChanged = IChallengeUrlChanged { show(session.challengeUrl) }
        poll(session).toTokens()
    }

    private fun AuthPollResult.toTokens() =
        SignInTokens(accountName, refreshToken, newGuardData?.ifEmpty { null })

    private suspend fun translatingErrors(block: suspend () -> SignInTokens): SignInTokens = try {
        block()
    } catch (e: SignInException) {
        throw e
    } catch (e: AuthenticationException) {
        throw SignInException(SteamResults.signInError(e.result), e)
    } catch (e: CancellationException) {
        // JavaSteam cancels its pending requests when the connection drops.
        currentCoroutineContext().ensureActive()
        throw SignInException(SignInError.CONNECTION, e)
    } catch (e: IllegalArgumentException) {
        throw SignInException(SignInError.CONNECTION, e) // The connection was already gone.
    } catch (e: AsyncJobFailedException) {
        throw SignInException(SignInError.STEAM_UNAVAILABLE, e)
    }

    /**
     * Accepts whichever comes first: a code typed by the user or an approval in the Steam app.
     * JavaSteam's own helper makes the user choose one of the two beforehand.
     */
    private suspend fun resolveGuard(session: CredentialsAuthSession, prompt: GuardPrompt): AuthPollResult {
        val types = session.allowedConfirmations.map { it.confirmationType }
        if (types.isEmpty() || EAuthSessionGuardType.k_EAuthSessionGuardType_None in types) {
            return poll(session)
        }
        val codeOption = session.allowedConfirmations.firstOrNull {
            it.confirmationType == EAuthSessionGuardType.k_EAuthSessionGuardType_DeviceCode ||
                it.confirmationType == EAuthSessionGuardType.k_EAuthSessionGuardType_EmailCode
        }
        val canApprove = EAuthSessionGuardType.k_EAuthSessionGuardType_DeviceConfirmation in types ||
            EAuthSessionGuardType.k_EAuthSessionGuardType_EmailConfirmation in types
        if (codeOption == null && !canApprove) throw SignInException(SignInError.GUARD_UNSUPPORTED)

        val isEmail = codeOption?.confirmationType == EAuthSessionGuardType.k_EAuthSessionGuardType_EmailCode
        val challenge = GuardChallenge(
            codeType = when {
                codeOption == null -> null
                isEmail -> GuardChallenge.CodeType.EMAIL
                else -> GuardChallenge.CodeType.AUTHENTICATOR
            },
            emailHint = codeOption?.associatedMessage?.takeIf { isEmail && it.isNotBlank() },
            canApproveInApp = canApprove,
        )
        prompt.show(challenge)

        return coroutineScope {
            val codes = launch {
                if (codeOption == null) return@launch
                while (true) {
                    val code = prompt.awaitCode()
                    prompt.show(challenge.copy(checkingCode = true))
                    try {
                        session.sendSteamGuardCode(code, codeOption.confirmationType).await()
                        return@launch
                    } catch (e: AuthenticationException) {
                        if (e.result !in WRONG_CODE) throw e
                        prompt.show(challenge.copy(lastCodeWasWrong = true))
                    }
                }
            }
            val result = poll(session)
            codes.cancel()
            result
        }
    }

    private suspend fun poll(session: AuthSession): AuthPollResult {
        val interval = (session.pollingInterval * 1000).toLong().coerceIn(1_000L, 10_000L)
        while (true) {
            session.pollAuthSessionStatus().await()?.let { return it }
            delay(interval)
        }
    }

    private companion object {
        val WRONG_CODE = setOf(EResult.InvalidLoginAuthCode, EResult.TwoFactorCodeMismatch)
    }
}
