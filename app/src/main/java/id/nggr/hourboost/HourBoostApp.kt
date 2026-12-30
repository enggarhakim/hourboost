package id.nggr.hourboost

import android.app.Application
import id.nggr.hourboost.data.local.LibraryFile
import id.nggr.hourboost.data.repository.SettingsRepository
import id.nggr.hourboost.notification.IdleNotifications
import id.nggr.hourboost.security.EncryptedSessionStorage
import id.nggr.hourboost.security.KeystoreCipher
import id.nggr.hourboost.service.IdleService
import id.nggr.hourboost.steam.JavaSteamGateway
import id.nggr.hourboost.steam.connection.NetworkMonitor
import id.nggr.hourboost.steam.session.SteamSessionManager
import id.nggr.hourboost.update.PackageCheck
import id.nggr.hourboost.update.Updater
import id.nggr.hourboost.util.DiagnosticLog
import id.nggr.hourboost.util.Redactor
import id.nggr.hourboost.util.SystemClocks
import id.nggr.hourboost.util.localized
import java.io.File
import java.security.Security
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.spongycastle.jce.provider.BouncyCastleProvider

class HourBoostApp : Application() {

    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        installCryptoProvider()
        graph = AppGraph(this)
        graph.start()
    }

    /**
     * JavaSteam would register its provider in first place. Adding it at the end beforehand keeps
     * Android's defaults for every other cryptographic operation, such as TLS and the Keystore.
     */
    private fun installCryptoProvider() {
        Security.addProvider(BouncyCastleProvider())
    }
}

/** The app's few long-lived objects, wired by hand. */
class AppGraph(private val app: Application) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val redactor = Redactor()
    val log = DiagnosticLog(redactor, SystemClocks)
    val settings = SettingsRepository(app, scope)

    private val http = OkHttpClient()
    val packages = PackageCheck(app)
    val updates = Updater(
        httpClient = http,
        installed = BuildConfig.VERSION_NAME,
        directory = File(app.cacheDir, "updates"),
        log = log,
        scope = scope,
        isInstallable = packages::isInstallable,
    )

    val session = SteamSessionManager(
        gateway = JavaSteamGateway(http, log),
        sessions = EncryptedSessionStorage(File(app.noBackupFilesDir, "session.bin"), KeystoreCipher(), log),
        libraries = LibraryFile(File(app.noBackupFilesDir, "library.txt"), log),
        settings = settings,
        network = NetworkMonitor(app, scope).network,
        clock = SystemClocks,
        log = log,
        redactor = redactor,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)),
    )

    /** Whether the app is visible, which decides between a notification and a message on screen. */
    @Volatile var isOnScreen = false
        private set

    fun setOnScreen(visible: Boolean) {
        isOnScreen = visible
        session.setUiVisible(visible)
    }

    fun start() {
        scope.launch {
            settings.awaitLoaded()
            session.start()
        }
        scope.launch {
            // Android renames existing channels when they are created again.
            settings.settings.map { it.language }.distinctUntilChanged().collect {
                IdleNotifications.createChannels(app.localized(it))
            }
        }
        scope.launch {
            session.state.map { it.needsService }.distinctUntilChanged().filter { it }.collect {
                IdleService.start(app, log)
            }
        }
    }
}
