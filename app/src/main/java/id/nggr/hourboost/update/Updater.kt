package id.nggr.hourboost.update

import id.nggr.hourboost.util.DiagnosticLog
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val release: Release) : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val percent: Int) : UpdateState

    /** Android asks the user before it installs [file]. */
    data class Ready(val release: Release, val file: File) : UpdateState
    data class Failed(val reason: UpdateError, val release: Release? = null) : UpdateState
}

enum class UpdateError {
    /** GitHub could not be reached. */
    OFFLINE,

    /** GitHub allows a limited number of questions per hour and address. */
    RATE_LIMITED,

    /** What arrived is not the file that GitHub describes. */
    DAMAGED,

    /** The package is signed with another key, so Android would refuse to install it. */
    OTHER_KEY,
}

/**
 * Looks for a newer version on GitHub and fetches it, but only when the user asks. Nothing about
 * the user, the account or the phone is sent.
 */
class Updater(
    httpClient: OkHttpClient,
    private val installed: String,
    private val directory: File,
    private val log: DiagnosticLog,
    private val scope: CoroutineScope,
    /** Whether Android would accept this package as an update of the installed app. */
    private val isInstallable: (File) -> Boolean,
    private val latestUrl: String = LATEST,
) {
    private val http = httpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var job: Job? = null

    private class Failure(val reason: UpdateError) : Exception(reason.name)

    fun check() = run(release = null) {
        _state.value = UpdateState.Checking
        val request = Request.Builder().url(latestUrl).header("Accept", "application/vnd.github+json").build()
        val release = http.newCall(request).execute().use { response ->
            when (response.code) {
                200 -> Release.parse(response.body.string())
                403, 429 -> throw Failure(UpdateError.RATE_LIMITED)
                else -> null
            }
        } ?: throw Failure(UpdateError.OFFLINE)
        _state.value = if (Release.isNewer(release.version, installed)) {
            UpdateState.Available(release)
        } else {
            UpdateState.UpToDate(release)
        }
    }

    fun download(release: Release) {
        val apk = release.apk ?: return
        run(release) {
            _state.value = UpdateState.Downloading(release, 0)
            directory.deleteRecursively()
            directory.mkdirs()
            val file = File(directory, "HourBoost.apk")
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            http.newCall(Request.Builder().url(apk.url).build()).execute().use { response ->
                if (!response.isSuccessful) throw Failure(UpdateError.OFFLINE)
                response.body.byteStream().use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            total += count
                            if (total > apk.size) throw Failure(UpdateError.DAMAGED)
                            _state.value = UpdateState.Downloading(release, (total * 100 / apk.size).toInt())
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (total != apk.size || (apk.sha256 != null && !apk.sha256.equals(hash, ignoreCase = true))) {
                throw Failure(UpdateError.DAMAGED)
            }
            if (!isInstallable(file)) throw Failure(UpdateError.OTHER_KEY)
            _state.value = UpdateState.Ready(release, file)
        }
    }

    /** Stops what is running and forgets the result. */
    fun reset() {
        job?.cancel()
        _state.value = UpdateState.Idle
    }

    private fun run(release: Release?, block: suspend CoroutineScope.() -> Unit) {
        job?.cancel()
        job = scope.launch(Dispatchers.IO) {
            val failure = try {
                block()
                return@launch
            } catch (e: CancellationException) {
                throw e
            } catch (e: Failure) {
                e.reason
            } catch (e: IOException) {
                log.add(TAG, e.javaClass.simpleName)
                UpdateError.OFFLINE
            }
            ensureActive()
            log.add(TAG, "Failed: $failure")
            _state.value = UpdateState.Failed(failure, release)
        }
    }

    private companion object {
        const val TAG = "update"
        const val LATEST = "https://api.github.com/repos/enggarhakim/hourboost/releases/latest"
    }
}
