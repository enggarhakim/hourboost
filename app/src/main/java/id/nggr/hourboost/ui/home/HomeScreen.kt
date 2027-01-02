package id.nggr.hourboost.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import id.nggr.hourboost.steam.session.indicator
import id.nggr.hourboost.ui.components.ChoiceDialog
import id.nggr.hourboost.ui.components.Command
import id.nggr.hourboost.ui.components.CommandGap
import id.nggr.hourboost.ui.components.Field
import id.nggr.hourboost.ui.components.Gutter
import id.nggr.hourboost.ui.components.LineHeight
import id.nggr.hourboost.ui.components.Mark
import id.nggr.hourboost.ui.components.Paragraph
import id.nggr.hourboost.ui.components.Prompt
import id.nggr.hourboost.ui.components.Rule
import id.nggr.hourboost.ui.components.StatusLight
import id.nggr.hourboost.ui.components.TerminalDialog
import id.nggr.hourboost.ui.components.Warning
import id.nggr.hourboost.ui.components.noticeText
import id.nggr.hourboost.ui.components.sortText
import id.nggr.hourboost.ui.components.statusColor
import id.nggr.hourboost.ui.components.statusText
import id.nggr.hourboost.ui.theme.Palette
import id.nggr.hourboost.util.Durations
import id.nggr.hourboost.util.SystemClocks
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

@OptIn(ExperimentalMaterial3Api::class)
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
    val targets by model.targets.collectAsStateWithLifecycle()
    val sort by model.sortOrder.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    var sorting by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var aiming by remember { mutableStateOf<Game?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val active = remember(state.idle.appIds) { state.idle.appIds.toSet() }

    // The list keeps its place by game, so a new order would otherwise open somewhere in the middle.
    val listState = rememberLazyListState()
    var shownSort by rememberSaveable { mutableStateOf(sort) }
    LaunchedEffect(games) {
        if (shownSort != sort) {
            shownSort = sort
            listState.scrollToItem(0)
        }
    }

    // A game that was just added is at the top.
    val added = games?.count { it.addedManually } ?: 0
    var shownAdded by remember { mutableIntStateOf(added) }
    LaunchedEffect(added) {
        if (added > shownAdded) listState.scrollToItem(0)
        shownAdded = added
    }

    LaunchedEffect(model) {
        model.messages.collectLatest {
            message = resources.getString(it, IdleLimits.MAX_SIMULTANEOUS_GAMES)
            delay(MESSAGE_MILLIS)
            message = null
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.padding(horizontal = Gutter)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CommandGap),
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusLight(state.indicator)
                    Text(
                        stringResource(R.string.app_name),
                        color = Palette.Accent,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                if (state.status == ConnectionStatus.OFFLINE || state.status == ConnectionStatus.RECONNECTING) {
                    Command(stringResource(R.string.reconnect_now), onReconnect)
                }
                Command(stringResource(R.string.settings), onOpenSettings)
            }
            Session(state, games?.size, sort)
            Controls(state.idle, selected, active, onStart, model::stopIdle)
            message?.let {
                Text(
                    "! $it",
                    color = Palette.Warning,
                    modifier = Modifier
                        .padding(vertical = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            state.notice?.let {
                Warning(stringResource(noticeText(it)), stringResource(R.string.dismiss), onDismissNotice)
            }
            Prompt(
                value = query,
                onValueChange = model::setQuery,
                prompt = "/",
                label = stringResource(R.string.search_hint),
                placeholder = stringResource(R.string.search_hint),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            ) {
                if (query.isNotEmpty()) {
                    Command(stringResource(R.string.clear_search), { model.setQuery("") })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (selected.isEmpty()) {
                    Command(stringResource(R.string.select_all), model::selectAllVisible, enabled = !games.isNullOrEmpty())
                } else {
                    Command(stringResource(R.string.unselect_all), model::clearSelection)
                }
                Command(stringResource(R.string.sort), { sorting = true })
                Command(stringResource(R.string.add), { adding = true })
                Command(
                    stringResource(if (state.libraryLoading) R.string.refreshing else R.string.refresh),
                    onRefresh,
                    enabled = state.status == ConnectionStatus.ONLINE && !state.libraryLoading,
                )
            }
        }
        Rule()
        PullToRefreshBox(
            isRefreshing = state.libraryLoading,
            onRefresh = onRefresh,
            indicator = {}, // The refresh command shows the progress as text.
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                val list = games
                if (list != null) {
                    if (list.isEmpty()) item(key = "empty", contentType = "empty") { EmptyLibrary(state, query) }
                    items(list, key = { it.appId }, contentType = { "game" }) { game ->
                        GameRow(
                            game = game,
                            order = sort,
                            checked = game.appId in selected,
                            idling = state.idle.phase == IdlePhase.RUNNING && game.appId in active,
                            target = targets[game.appId],
                            onToggle = { model.toggle(game.appId) },
                            onTarget = { aiming = game },
                            onRemove = { model.removeManual(game.appId) },
                        )
                    }
                }
            }
        }
    }
    if (sorting) {
        ChoiceDialog(
            title = stringResource(R.string.sort_by),
            options = SortOrder.entries,
            current = sort,
            label = { stringResource(sortText(it)) },
            cancelLabel = stringResource(R.string.cancel),
            onChoose = model::setSortOrder,
            onClose = { sorting = false },
        )
    }
    aiming?.let { game ->
        TargetDialog(
            game = game,
            current = targets[game.appId],
            onSave = { model.setTarget(game.appId, it) },
            onClose = { aiming = null },
        )
    }
    if (adding) AddGameDialog(onAdd = model::addManually, onClose = { adding = false })
}

@Composable
private fun Session(state: SteamState, listed: Int?, sort: SortOrder) {
    val idle = state.idle
    Column(Modifier.padding(bottom = 6.dp)) {
        Field(
            stringResource(R.string.field_user),
            state.account?.let { it.displayName ?: it.name }.orEmpty(),
        )
        Field(
            stringResource(R.string.field_steam),
            stringResource(statusText(state.status)),
            statusColor(state.status),
        )
        // The technical reason helps more than an endless "reconnecting".
        state.problem?.let { Field(stringResource(R.string.field_reason), it, Palette.Warning) }
        Field(
            stringResource(R.string.field_idle),
            stringResource(
                when (idle.phase) {
                    IdlePhase.STOPPED -> R.string.idle_stopped
                    IdlePhase.RUNNING -> R.string.idle_running
                    IdlePhase.RECOVERING -> R.string.idle_recovering
                    IdlePhase.BLOCKED -> R.string.idle_blocked
                },
                idle.appIds.size,
            ),
            when (idle.phase) {
                IdlePhase.STOPPED -> Palette.TextMuted
                IdlePhase.RUNNING -> Palette.Connected
                else -> Palette.Warning
            },
        )
        SessionClock(idle)
        Field(
            stringResource(R.string.field_games),
            stringResource(
                if (sort == SortOrder.FREE || sort == SortOrder.PAID) {
                    R.string.list_summary_first
                } else {
                    R.string.list_summary
                },
                listed?.let { String.format(Locale.US, "%,d", it) } ?: "-",
                stringResource(sortText(sort)),
            ),
        )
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
    Field(
        stringResource(R.string.field_time),
        stringResource(R.string.session_time, Durations.clock(idle.elapsedMillis(now))),
    )
}

@Composable
private fun GameRow(
    game: Game,
    order: SortOrder,
    checked: Boolean,
    idling: Boolean,
    target: Int?,
    onToggle: () -> Unit,
    onTarget: () -> Unit,
    onRemove: () -> Unit,
) {
    val idlingText = stringResource(R.string.game_idling)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(if (checked) Palette.Surface else Palette.Background)
            .toggleable(checked, role = Role.Checkbox) { onToggle() }
            .semantics { if (idling) stateDescription = idlingText }
            .heightIn(min = LineHeight)
            .padding(horizontal = Gutter),
    ) {
        Mark(if (checked) "[x]" else "[ ]", checked)
        Text(
            game.title,
            color = when {
                idling -> Palette.Connected
                checked -> Palette.Accent
                else -> Palette.Text
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (idling) Mark("*", on = true)
        if (!game.addedManually || game.playtimeMinutes > 0) {
            Text(detailOf(game, order), color = Palette.TextMuted, maxLines = 1)
            if (checked) {
                Command(
                    target?.let { stringResource(R.string.target_hours, it) } ?: stringResource(R.string.target),
                    onTarget,
                )
            }
        }
        if (game.addedManually) Command(stringResource(R.string.remove_game), onRemove)
    }
}

/** Shows what the list is sorted by, so that the order explains itself. */
@Composable
private fun detailOf(game: Game, order: SortOrder): String = when (order) {
    SortOrder.RECENTLY_PLAYED -> Durations.date(game.lastPlayedAt)
    SortOrder.RECENTLY_ADDED -> Durations.date(game.addedAt)
    SortOrder.FREE, SortOrder.PAID -> game.free?.let {
        stringResource(
            R.string.tagged_playtime,
            stringResource(if (it) R.string.sort_free else R.string.sort_paid),
            Durations.playtime(game.playtimeMinutes),
        )
    } ?: Durations.playtime(game.playtimeMinutes)

    SortOrder.PLAYTIME, SortOrder.TITLE -> Durations.playtime(game.playtimeMinutes)
}

@Composable
private fun EmptyLibrary(state: SteamState, query: String) = Paragraph(
    stringResource(
        when {
            query.isNotBlank() -> R.string.empty_search
            state.libraryLoading || state.libraryUpdatedAt == 0L -> R.string.empty_waiting
            else -> R.string.empty_library
        },
    ),
    color = Palette.TextMuted,
    modifier = Modifier.padding(Gutter),
)

@Composable
private fun Controls(
    idle: IdleState,
    selected: Set<Int>,
    active: Set<Int>,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).background(Palette.Surface).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CommandGap),
    ) {
        Text(
            stringResource(R.string.selection_count, selected.size, IdleLimits.MAX_SIMULTANEOUS_GAMES),
            color = Palette.TextMuted,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        if (idle.isRequested) {
            if (selected.isNotEmpty() && selected != active) {
                Command(stringResource(R.string.apply_changes), onStart)
            }
            Command(stringResource(R.string.stop_idle), onStop, color = Palette.Error)
        } else {
            Command(
                stringResource(R.string.start_idle),
                onStart,
                enabled = selected.isNotEmpty(),
                color = Palette.Connected,
            )
        }
    }
}

@Composable
private fun AddGameDialog(onAdd: (String) -> Boolean, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    TerminalDialog(
        title = stringResource(R.string.add_game),
        onDismiss = onClose,
        actions = {
            Command(stringResource(R.string.cancel), onClose)
            Command(stringResource(R.string.add), { if (onAdd(text)) onClose() else invalid = true })
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Paragraph(stringResource(R.string.add_game_help))
            Prompt(
                value = text,
                onValueChange = {
                    text = it
                    invalid = false
                },
                prompt = "id>",
                label = stringResource(R.string.app_id),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            if (invalid) Text("! ${stringResource(R.string.add_game_invalid)}", color = Palette.Error)
        }
    }
}

@Composable
private fun TargetDialog(game: Game, current: Int?, onSave: (Int) -> Unit, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(current?.toString().orEmpty()) }
    var tooLow by rememberSaveable { mutableStateOf(false) }
    TerminalDialog(
        title = stringResource(R.string.target_title),
        onDismiss = onClose,
        actions = {
            Command(stringResource(R.string.cancel), onClose)
            Command(
                stringResource(R.string.save),
                {
                    val hours = text.toIntOrNull() ?: 0
                    tooLow = hours > 0 && hours * 60 <= game.playtimeMinutes
                    if (!tooLow) {
                        onSave(hours)
                        onClose()
                    }
                },
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(game.title, color = Palette.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Paragraph(stringResource(R.string.target_help, Durations.playtime(game.playtimeMinutes)))
            Prompt(
                value = text,
                onValueChange = { input ->
                    text = input.filter { it in '0'..'9' }.take(5)
                    tooLow = false
                },
                prompt = "h>",
                label = stringResource(R.string.target_title),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            if (tooLow) Text("! ${stringResource(R.string.target_too_low)}", color = Palette.Error)
        }
    }
}

private const val MESSAGE_MILLIS = 4_000L
