package id.nggr.hourboost.ui.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.nggr.hourboost.AppGraph
import id.nggr.hourboost.R
import id.nggr.hourboost.data.model.Game
import id.nggr.hourboost.data.model.SortOrder
import id.nggr.hourboost.steam.idle.IdleLimits
import id.nggr.hourboost.steam.library.GameFilter
import id.nggr.hourboost.steam.session.ConnectionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class)
class HomeViewModel(private val graph: AppGraph) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _selected = MutableStateFlow<Set<Int>>(emptySet())
    val selected: StateFlow<Set<Int>> = _selected.asStateFlow()

    private val messageChannel = Channel<Int>(Channel.CONFLATED)

    /** String resources for short messages. */
    val messages = messageChannel.receiveAsFlow()

    val sortOrder: StateFlow<SortOrder> = graph.settings.settings.map { it.sortOrder }
        .stateIn(viewModelScope, SharingStarted.Eagerly, graph.settings.settings.value.sortOrder)

    /** Hours of playtime at which a game stops idling, by App ID. */
    val targets: StateFlow<Map<Int, Int>> = graph.settings.settings.map { it.targetHours }
        .stateIn(viewModelScope, SharingStarted.Eagerly, graph.settings.settings.value.targetHours)

    /** The visible games, or null until the first result is there. */
    val games: StateFlow<List<Game>?> = combine(
        graph.session.library,
        graph.settings.settings.map { it.manualAppIds to it.manualTitles }.distinctUntilChanged(),
        _query.debounce { if (it.isEmpty()) 0L else SEARCH_DELAY_MILLIS },
        sortOrder,
    ) { library, manual, query, order ->
        GameFilter.apply(GameFilter.withManual(library, manual.first, manual.second), query, order)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            combine(graph.session.state, graph.session.library, graph.settings.settings) { state, library, settings ->
                val untitled = settings.manualAppIds - settings.manualTitles.keys - library.map { it.appId }.toSet()
                if (state.status == ConnectionStatus.ONLINE) untitled else emptySet()
            }.distinctUntilChanged().filter { it.isNotEmpty() }.collect { untitled ->
                graph.settings.addManualTitles(graph.session.titlesOf(untitled))
            }
        }
        viewModelScope.launch {
            _selected.value = graph.settings.awaitLoaded().selectedAppIds
            launch {
                _selected.drop(1).debounce(SAVE_DELAY_MILLIS).collect(graph.settings::setSelected)
            }
            // A selection belongs to the account it was made with.
            graph.session.state.map { it.account != null }.distinctUntilChanged().drop(1)
                .filter { !it }
                .collect { _selected.value = emptySet() }
        }
    }

    fun setQuery(text: String) {
        _query.value = text
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch { graph.settings.setSortOrder(order) }
    }

    fun setTarget(appId: Int, hours: Int) {
        viewModelScope.launch { graph.settings.setTarget(appId, hours) }
    }

    fun toggle(appId: Int) {
        var full = false
        _selected.update { current ->
            full = appId !in current && current.size >= IdleLimits.MAX_SIMULTANEOUS_GAMES
            when {
                appId in current -> current - appId
                full -> current
                else -> current + appId
            }
        }
        if (full) say(R.string.message_limit)
    }

    fun selectAllVisible() {
        val visible = games.value.orEmpty().map { it.appId }
        val wanted = _selected.value + visible
        _selected.value = IdleLimits.sanitize(wanted).toSet()
        if (wanted.size > IdleLimits.MAX_SIMULTANEOUS_GAMES) say(R.string.message_select_all_limit)
    }

    fun clearSelection() {
        _selected.value = emptySet()
    }

    /** Returns false when [input] is not an App ID. */
    fun addManually(input: String): Boolean {
        val appId = GameFilter.parseAppId(input) ?: return false
        viewModelScope.launch {
            val manual = graph.settings.settings.first().manualAppIds
            graph.settings.setManual(manual + appId)
        }
        if (appId !in _selected.value) toggle(appId)
        // A search would hide the new game.
        _query.value = ""
        return true
    }

    fun removeManual(appId: Int) {
        _selected.update { it - appId }
        viewModelScope.launch {
            graph.settings.setManual(graph.settings.settings.first().manualAppIds - appId)
        }
    }

    /** Starts idling, or changes the games of the session that is already active. */
    fun startIdle() = graph.session.startIdle(_selected.value)

    fun stopIdle() = graph.session.stopIdle()

    private fun say(@StringRes message: Int) {
        messageChannel.trySend(message)
    }

    private companion object {
        const val SEARCH_DELAY_MILLIS = 200L
        const val SAVE_DELAY_MILLIS = 500L
    }
}
