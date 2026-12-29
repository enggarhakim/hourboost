package id.nggr.hourboost

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import id.nggr.hourboost.data.model.Accent
import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.data.model.ThemeMode
import id.nggr.hourboost.data.repository.SettingsRepository
import id.nggr.hourboost.notification.IdleNotifications
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.ui.components.Command
import id.nggr.hourboost.ui.components.Paragraph
import id.nggr.hourboost.ui.components.TerminalDialog
import id.nggr.hourboost.ui.home.HomeScreen
import id.nggr.hourboost.ui.home.HomeViewModel
import id.nggr.hourboost.ui.login.LoginScreen
import id.nggr.hourboost.ui.settings.LicensesScreen
import id.nggr.hourboost.ui.settings.SettingsScreen
import id.nggr.hourboost.ui.theme.HourBoostTheme
import id.nggr.hourboost.ui.theme.Palette
import id.nggr.hourboost.ui.theme.paletteOf
import kotlinx.coroutines.launch

private enum class Screen { HOME, SETTINGS, LICENSES }

class MainActivity : ComponentActivity() {

    private val graph get() = (application as HourBoostApp).graph

    private val home: HomeViewModel by viewModels {
        viewModelFactory { initializer { HomeViewModel(graph) } }
    }

    /** Idling works without notifications, so it starts whatever the answer is. */
    private val askForNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { home.startIdle() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        graph.session.resumeInterruptedIdle()
        setContent {
            val settings by graph.settings.settings.collectAsStateWithLifecycle()
            LaunchedEffect(settings.themeMode) { styleSystemBars(settings.themeMode) }
            HourBoostTheme(settings.themeMode, settings.accent) {
                Surface(Modifier.fillMaxSize(), color = Palette.Background) {
                    val state by graph.session.state.collectAsStateWithLifecycle()
                    Content(state, settings)
                }
            }
        }
    }

    /** Keeps the clock and the navigation bar readable on the chosen background. */
    private fun styleSystemBars(mode: ThemeMode) {
        val background = paletteOf(mode, Accent.MONO).background.toArgb()
        val style = if (mode == ThemeMode.LIGHT) {
            SystemBarStyle.light(background, background)
        } else {
            SystemBarStyle.dark(background)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        window.decorView.setBackgroundColor(background)
    }

    override fun onStart() {
        super.onStart()
        graph.setOnScreen(true)
        IdleNotifications.clearAlert(this)
    }

    override fun onStop() {
        graph.setOnScreen(false)
        super.onStop()
    }

    @Composable
    private fun Content(state: SteamState, settings: AppSettings) {
        val session = graph.session
        if (state.status == ConnectionStatus.LOADING) return
        if (!settings.disclosureAccepted) {
            Disclosure()
            return
        }
        var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
        if (state.account == null) {
            LoginScreen(
                state = state,
                onSignIn = { name, password, remember ->
                    screen = Screen.HOME
                    session.signIn(name, password, remember)
                },
                onSubmitCode = session::submitGuardCode,
                onCancel = session::cancelSignIn,
                onDismissNotice = session::dismissNotice,
            )
            return
        }
        BackHandler(enabled = screen != Screen.HOME) {
            screen = if (screen == Screen.LICENSES) Screen.SETTINGS else Screen.HOME
        }
        when (screen) {
            Screen.HOME -> HomeScreen(
                state = state,
                model = home,
                onStart = ::startIdle,
                onRefresh = session::refreshLibrary,
                onReconnect = session::reconnectNow,
                onDismissNotice = session::dismissNotice,
                onOpenSettings = { screen = Screen.SETTINGS },
            )

            Screen.SETTINGS -> SettingsScreen(
                state = state,
                settings = settings,
                onBack = { screen = Screen.HOME },
                onOpenLicenses = { screen = Screen.LICENSES },
                onAutoReconnect = { save { setAutoReconnect(it) } },
                onRestoreIdle = { save { setRestoreIdle(it) } },
                onTheme = { save { setThemeMode(it) } },
                onAccent = { save { setAccent(it) } },
                onSort = { save { setSortOrder(it) } },
                onLimit = { save { setIdleLimit(it) } },
                exportLog = ::diagnostics,
                onSignOut = session::signOut,
            )

            Screen.LICENSES -> LicensesScreen(onBack = { screen = Screen.SETTINGS })
        }
    }

    @Composable
    private fun Disclosure() = TerminalDialog(
        title = stringResource(R.string.disclosure_title),
        onDismiss = {},
        dismissible = false,
        actions = {
            Command(stringResource(R.string.disclosure_leave), ::finish)
            Command(stringResource(R.string.disclosure_accept), { save { acceptDisclosure() } })
        },
    ) { Paragraph(stringResource(R.string.disclosure_body)) }

    private fun startIdle() {
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
        ) {
            askForNotifications.launch(permission)
        } else {
            home.startIdle()
        }
    }

    private fun save(change: suspend SettingsRepository.() -> Unit) {
        lifecycleScope.launch { graph.settings.change() }
    }

    private fun diagnostics(): String =
        "HourBoost ${BuildConfig.VERSION_NAME}, Android API ${Build.VERSION.SDK_INT}, " +
            "${Build.MANUFACTURER} ${Build.MODEL}\n\n${graph.log.export()}"
}
