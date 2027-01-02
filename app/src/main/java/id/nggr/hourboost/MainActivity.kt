package id.nggr.hourboost

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import id.nggr.hourboost.data.model.Accent
import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.data.model.Language
import id.nggr.hourboost.data.model.ThemeMode
import id.nggr.hourboost.data.repository.SettingsRepository
import id.nggr.hourboost.notification.IdleNotifications
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.ui.components.Command
import id.nggr.hourboost.ui.components.CommandGap
import id.nggr.hourboost.ui.components.Paragraph
import id.nggr.hourboost.ui.components.TerminalDialog
import id.nggr.hourboost.ui.home.HomeScreen
import id.nggr.hourboost.ui.home.HomeViewModel
import id.nggr.hourboost.ui.login.LoginScreen
import id.nggr.hourboost.ui.settings.AboutScreen
import id.nggr.hourboost.ui.settings.LicensesScreen
import id.nggr.hourboost.ui.settings.SettingsScreen
import id.nggr.hourboost.ui.settings.UpdateDialog
import id.nggr.hourboost.ui.settings.isBatteryUnrestricted
import id.nggr.hourboost.ui.settings.openBatterySettings
import id.nggr.hourboost.ui.theme.HourBoostTheme
import id.nggr.hourboost.ui.theme.Palette
import id.nggr.hourboost.ui.theme.paletteOf
import id.nggr.hourboost.util.localized
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

private enum class Screen { HOME, SETTINGS, ABOUT, LICENSES }

class MainActivity : ComponentActivity() {

    private val graph get() = (application as HourBoostApp).graph

    private val home: HomeViewModel by viewModels {
        viewModelFactory { initializer { HomeViewModel(graph) } }
    }

    /** Idling works without notifications, so it starts whatever the answer is. */
    private val askForNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { askForBattery() }

    private val askForExemption =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (startAfterExemption) home.startIdle()
            startAfterExemption = false
        }

    private var startAfterExemption = false

    private var offeringExemption by mutableStateOf(false)
    private var showingUpdate by mutableStateOf(false)

    /** The language is read before anything is drawn, so that no text appears in the wrong one. */
    override fun attachBaseContext(base: Context) {
        val settings = (base.applicationContext as HourBoostApp).graph.settings
        language = runBlocking { settings.awaitLoaded() }.language
        super.attachBaseContext(base.localized(language))
    }

    private lateinit var language: Language

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        graph.session.resumeInterruptedIdle()
        setContent {
            val settings by graph.settings.settings.collectAsStateWithLifecycle()
            LaunchedEffect(settings.themeMode) { styleSystemBars(settings.themeMode) }
            LaunchedEffect(settings.language) { if (settings.language != language) recreate() }
            HourBoostTheme(settings.themeMode, settings.accent) {
                Surface(Modifier.fillMaxSize(), color = Palette.Background) {
                    val state by graph.session.state.collectAsStateWithLifecycle()
                    Content(state, settings)
                    if (showingUpdate) Update()
                    if (offeringExemption) Exemption()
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
            Disclosure(settings)
            return
        }
        var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
        if (state.account == null) {
            LoginScreen(
                state = state,
                settings = settings,
                onSignIn = { name, password, remember ->
                    screen = Screen.HOME
                    session.signIn(name, password, remember)
                },
                onSignInWithQr = { remember ->
                    screen = Screen.HOME
                    session.signInWithQr(remember)
                },
                onOpenPage = ::openPage,
                onSubmitCode = session::submitGuardCode,
                onCancel = session::cancelSignIn,
                onDismissNotice = session::dismissNotice,
                onTheme = { save { setThemeMode(it) } },
                onAccent = { save { setAccent(it) } },
                onLanguage = { save { setLanguage(it) } },
                onOpenUpdate = ::openUpdate,
            )
            return
        }
        BackHandler(enabled = screen != Screen.HOME) {
            screen = when (screen) {
                Screen.LICENSES -> Screen.ABOUT
                Screen.ABOUT -> Screen.SETTINGS
                else -> Screen.HOME
            }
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
                onOpenAbout = { screen = Screen.ABOUT },
                onOpenUpdate = ::openUpdate,
                onAutoReconnect = { save { setAutoReconnect(it) } },
                onRestoreIdle = { save { setRestoreIdle(it) } },
                onShowOnSteam = { save { setShowOnSteam(it) } },
                onTheme = { save { setThemeMode(it) } },
                onAccent = { save { setAccent(it) } },
                onLanguage = { save { setLanguage(it) } },
                onSort = { save { setSortOrder(it) } },
                onLimit = { save { setIdleLimit(it) } },
                exportLog = ::diagnostics,
                onSignOut = session::signOut,
                onAllowBattery = ::requestExemption,
            )

            Screen.ABOUT -> AboutScreen(
                onBack = { screen = Screen.SETTINGS },
                onOpen = ::openPage,
                onOpenLicenses = { screen = Screen.LICENSES },
            )

            Screen.LICENSES -> LicensesScreen(onBack = { screen = Screen.ABOUT })
        }
    }

    @Composable
    private fun Disclosure(settings: AppSettings) = TerminalDialog(
        title = stringResource(R.string.disclosure_title),
        onDismiss = {},
        dismissible = false,
        actions = {
            Command(stringResource(R.string.disclosure_leave), ::finish)
            Command(stringResource(R.string.disclosure_accept), { save { acceptDisclosure() } })
        },
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Paragraph(stringResource(R.string.disclosure_body))
            Row(horizontalArrangement = Arrangement.spacedBy(CommandGap)) {
                Language.entries.filter { it != settings.language }.forEach { other ->
                    Command(other.label, { save { setLanguage(other) } })
                }
            }
        }
    }

    @Composable
    private fun Update() {
        val state by graph.updates.state.collectAsStateWithLifecycle()
        UpdateDialog(
            state = state,
            onCheck = graph.updates::check,
            onDownload = graph.updates::download,
            onInstall = { if (!graph.packages.install(this, it.file)) openPage(it.release.pageUrl) },
            onOpenPage = ::openPage,
            onClose = {
                showingUpdate = false
                graph.updates.reset()
            },
        )
    }

    private fun openUpdate() {
        showingUpdate = true
        graph.updates.check()
    }

    private fun openPage(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, url, Toast.LENGTH_LONG).show()
        }
    }

    /** Explains the question before Android asks it. */
    @Composable
    private fun Exemption() {
        val later = {
            offeringExemption = false
            home.startIdle()
        }
        TerminalDialog(
            title = stringResource(R.string.battery),
            onDismiss = later,
            actions = {
                Command(stringResource(R.string.battery_later), later)
                Command(
                    stringResource(R.string.battery_allow),
                    {
                        offeringExemption = false
                        startAfterExemption = true
                        requestExemption()
                    },
                )
            },
        ) { Paragraph(stringResource(R.string.battery_question)) }
    }

    /** HourBoost holds a connection for hours, which is what the exemption is meant for. */
    @SuppressLint("BatteryLife")
    private fun requestExemption() {
        val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri())
        try {
            askForExemption.launch(request)
        } catch (_: ActivityNotFoundException) {
            openBatterySettings()
            if (startAfterExemption) home.startIdle()
            startAfterExemption = false
        }
    }

    /** Offered once, at the first start of an idle session. */
    private fun askForBattery() {
        if (isBatteryUnrestricted() || graph.settings.settings.value.batteryAsked) {
            home.startIdle()
        } else {
            save { setBatteryAsked() }
            offeringExemption = true
        }
    }

    private fun startIdle() {
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
        ) {
            askForNotifications.launch(permission)
        } else {
            askForBattery()
        }
    }

    private fun save(change: suspend SettingsRepository.() -> Unit) {
        lifecycleScope.launch { graph.settings.change() }
    }

    private fun diagnostics(): String =
        "HourBoost ${BuildConfig.VERSION_NAME}, Android API ${Build.VERSION.SDK_INT}, " +
            "${Build.MANUFACTURER} ${Build.MODEL}\n\n${graph.log.export()}"
}
