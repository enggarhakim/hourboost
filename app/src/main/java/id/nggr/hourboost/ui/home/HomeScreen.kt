package id.nggr.hourboost.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import id.nggr.hourboost.R
import id.nggr.hourboost.data.model.Game
import id.nggr.hourboost.data.model.SortOrder
import id.nggr.hourboost.steam.idle.IdleLimits
import id.nggr.hourboost.steam.idle.IdlePhase
import id.nggr.hourboost.steam.idle.IdleState
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.ui.components.ActionIcon
import id.nggr.hourboost.ui.components.Banner
import id.nggr.hourboost.ui.components.StatusLabel
import id.nggr.hourboost.ui.components.noticeText
import id.nggr.hourboost.ui.components.sortText
import id.nggr.hourboost.ui.theme.Palette
import id.nggr.hourboost.util.Durations
import id.nggr.hourboost.util.SystemClocks
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    state: SteamState,
    model: HomeViewModel,
    onStart: () -> Unit,
    onRefresh: () -> Unit,
    onReconnect: () -> Unit,
    onDismissNotice: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val games by model.games.collectAsStateWithLifecycle()
    val selected by model.selected.collectAsStateWithLifecycle()
    val query by model.query.collectAsStateWithLifecycle()
    val sort by model.sortOrder.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var adding by rememberSaveable { mutableStateOf(false) }
    val active = remember(state.idle.appIds) { state.idle.appIds.toSet() }

    LaunchedEffect(model) {
        model.messages.collect {
            snackbar.showSnackbar(resources.getString(it, IdleLimits.MAX_SIMULTANEOUS_GAMES))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        StatusLabel(state.status)
                    }
                },
                actions = { ActionIcon(R.drawable.ic_settings, R.string.settings, onOpenSettings) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Background),
            )
        },
        bottomBar = {
            IdleControls(
                idle = state.idle,
                selected = selected,
                active = active,
                onStart = onStart,
                onStop = model::stopIdle,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.libraryLoading,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(Modifier.fillMaxSize()) {
                item(key = "session", contentType = "session") {
                    Column(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        state.notice?.let { Banner(stringResource(noticeText(it)), onDismissNotice) }
                        SessionPanel(state, selected.size, onReconnect)
                    }
                }
                stickyHeader(key = "tools", contentType = "tools") {
                    LibraryTools(
                        query = query,
                        onQueryChange = model::setQuery,
                        sort = sort,
                        onSortChange = model::setSortOrder,
                        refreshing = state.libraryLoading,
                        canRefresh = state.status == ConnectionStatus.ONLINE,
                        onRefresh = onRefresh,
                        onAdd = { adding = true },
                        hasSelection = selected.isNotEmpty(),
                        onSelectAll = model::selectAllVisible,
                        onClear = model::clearSelection,
                    )
                }
                val list = games
                if (list != null) {
                    if (list.isEmpty()) {
                        item(key = "empty", contentType = "empty") { EmptyLibrary(state, query) }
                    }
                    items(list, key = { it.appId }, contentType = { "game" }) { game ->
                        GameRow(
                            game = game,
                            checked = game.appId in selected,
                            idling = state.idle.phase == IdlePhase.RUNNING && game.appId in active,
                            onToggle = { model.toggle(game.appId) },
                            onRemove = { model.removeManual(game.appId) },
                        )
                    }
                }
            }
        }
    }
    if (adding) AddGameDialog(onAdd = model::addManually, onClose = { adding = false })
}

@Composable
private fun SessionPanel(state: SteamState, selectedCount: Int, onReconnect: () -> Unit) {
    val idle = state.idle
    Surface(color = Palette.Surface, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                state.account?.let { it.displayName ?: it.name }.orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(
                    when (idle.phase) {
                        IdlePhase.STOPPED -> R.string.idle_stopped
                        IdlePhase.RUNNING -> R.string.idle_running
                        IdlePhase.RECOVERING -> R.string.idle_recovering
                        IdlePhase.BLOCKED -> R.string.idle_blocked
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = when (idle.phase) {
                    IdlePhase.STOPPED -> Palette.TextMuted
                    IdlePhase.RUNNING -> Palette.Connected
                    else -> Palette.Warning
                },
            )
            SessionClock(idle)
            Text(
                stringResource(
                    R.string.session_counts,
                    selectedCount,
                    if (idle.phase == IdlePhase.RUNNING) idle.appIds.size else 0,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextMuted,
            )
            if (state.status == ConnectionStatus.OFFLINE || state.status == ConnectionStatus.RECONNECTING) {
                TextButton(onClick = onReconnect) { Text(stringResource(R.string.reconnect_now)) }
            }
        }
    }
}

/** Ticks only while the session runs and the screen is visible. */
@Composable
private fun SessionClock(idle: IdleState) {
    var now by remember { mutableLongStateOf(SystemClocks.monotonicMillis()) }
    val owner = LocalLifecycleOwner.current
    if (idle.phase == IdlePhase.RUNNING) {
        LaunchedEffect(idle, owner) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    now = SystemClocks.monotonicMillis()
                    delay(1_000 - idle.elapsedMillis(now) % 1_000)
                }
            }
        }
    }
    Text(
        Durations.clock(idle.elapsedMillis(now)),
        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
    )
    Text(
        stringResource(R.string.session_time_note),
        style = MaterialTheme.typography.bodySmall,
        color = Palette.TextMuted,
    )
}

@Composable
private fun LibraryTools(
    query: String,
    onQueryChange: (String) -> Unit,
    sort: SortOrder,
    onSortChange: (SortOrder) -> Unit,
    refreshing: Boolean,
    canRefresh: Boolean,
    onRefresh: () -> Unit,
    onAdd: () -> Unit,
    hasSelection: Boolean,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
) {
    var sorting by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().background(Palette.Background).padding(horizontal = 16.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            singleLine = true,
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    ActionIcon(R.drawable.ic_close, R.string.clear_search, { onQueryChange("") })
                }
            },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onSelectAll) { Text(stringResource(R.string.select_all)) }
            TextButton(onClick = onClear, enabled = hasSelection) { Text(stringResource(R.string.clear)) }
            Box(Modifier.weight(1f))
            ActionIcon(R.drawable.ic_add, R.string.add_game, onAdd)
            ActionIcon(
                R.drawable.ic_refresh,
                R.string.refresh,
                onRefresh,
                enabled = canRefresh && !refreshing,
            )
            Box {
                ActionIcon(R.drawable.ic_sort, R.string.sort, { sorting = true })
                DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }) {
                    SortOrder.entries.forEach { order ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(sortText(order)),
                                    color = if (order == sort) Palette.Accent else Palette.Text,
                                )
                            },
                            trailingIcon = {
                                if (order == sort) {
                                    Icon(
                                        painterResource(R.drawable.ic_check),
                                        contentDescription = stringResource(R.string.selected),
                                    )
                                }
                            },
                            onClick = {
                                sorting = false
                                onSortChange(order)
                            },
                        )
                    }
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun GameRow(
    game: Game,
    checked: Boolean,
    idling: Boolean,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Checkbox) { onToggle() }
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(Modifier.weight(1f)) {
            Text(game.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (idling) {
                Text(
                    stringResource(R.string.game_idling),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Connected,
                )
            }
        }
        if (game.addedManually) {
            ActionIcon(R.drawable.ic_close, R.string.remove_game, onRemove)
        } else {
            Text(
                Durations.playtime(game.playtimeMinutes),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextMuted,
            )
        }
    }
}

@Composable
private fun EmptyLibrary(state: SteamState, query: String) {
    Text(
        stringResource(
            when {
                query.isNotBlank() -> R.string.empty_search
                state.libraryLoading || state.libraryUpdatedAt == 0L -> R.string.empty_waiting
                else -> R.string.empty_library
            },
        ),
        color = Palette.TextMuted,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
    )
}

@Composable
private fun IdleControls(
    idle: IdleState,
    selected: Set<Int>,
    active: Set<Int>,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(color = Palette.Surface) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                pluralStringResource(R.plurals.games_selected, selected.size, selected.size),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextMuted,
                modifier = Modifier.weight(1f),
            )
            if (idle.isRequested) {
                if (selected.isNotEmpty() && selected != active) {
                    OutlinedButton(onClick = onStart, shape = MaterialTheme.shapes.medium) {
                        Text(stringResource(R.string.apply_changes))
                    }
                }
                Button(
                    onClick = onStop,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Palette.Elevated,
                        contentColor = Palette.Text,
                    ),
                ) {
                    Text(stringResource(R.string.stop_idle))
                }
            } else {
                Button(
                    onClick = onStart,
                    enabled = selected.isNotEmpty(),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text(stringResource(R.string.start_idle))
                }
            }
        }
    }
}

@Composable
private fun AddGameDialog(onAdd: (String) -> Boolean, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.add_game)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.add_game_help))
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        invalid = false
                    },
                    label = { Text(stringResource(R.string.app_id)) },
                    singleLine = true,
                    isError = invalid,
                    supportingText = {
                        if (invalid) Text(stringResource(R.string.add_game_invalid))
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (onAdd(text)) onClose() else invalid = true }) {
                Text(stringResource(R.string.add))
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
