package local.animeseven.ui.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import local.animeseven.AppContainer
import local.animeseven.data.AnimeSevenException
import local.animeseven.data.ErrorKind
import local.animeseven.data.FairyCatalog
import local.animeseven.data.SeriesCard
import local.animeseven.ui.errorText

enum class SearchFilter(val label: String) {
    All("ทั้งหมด"), Dub("พากย์ไทย"), Sub("ซับไทย"), Finished("จบแล้ว");

    fun accepts(c: SeriesCard): Boolean = when (this) {
        All -> true
        Dub -> c.dub
        Sub -> c.sub
        Finished -> c.fullTitle.contains("จบแล้ว")
    }
}

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Done(val cards: List<SeriesCard>) : SearchState
    data class Failed(val message: String) : SearchState
}

sealed interface IdleCards {
    data object Loading : IdleCards
    data class Ready(val cards: List<SeriesCard>) : IdleCards
    data class Failed(val message: String) : IdleCards
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(private val c: AppContainer) : ViewModel() {
    var query by mutableStateOf("")
    var filter by mutableStateOf(SearchFilter.All)

    private val _state = MutableStateFlow<SearchState>(SearchState.Idle)
    val state: StateFlow<SearchState> = _state.asStateFlow()

    private val _idle = MutableStateFlow<IdleCards>(IdleCards.Loading)
    val idleCards: StateFlow<IdleCards> = _idle.asStateFlow()

    /** Bumped by [retry] to re-run the current query. */
    private val retryTick = MutableStateFlow(0)

    init {
        retryIdle()
        viewModelScope.launch {
            snapshotFlow { query.trim() }
                .distinctUntilChanged()
                .debounce { if (it.isEmpty()) 0L else 400L }
                .collectLatest { run(it) }
        }
        viewModelScope.launch {
            retryTick.collectLatest { if (it > 0) run(query.trim()) }
        }
    }

    private suspend fun run(q: String) {
        if (q.isEmpty()) {
            _state.value = SearchState.Idle
            return
        }
        _state.value = SearchState.Loading
        // FairyAnime titles live in the local catalog: match them here, ahead of the web results
        val local = FairyCatalog.all().filter { it.title.contains(q, ignoreCase = true) }.map {
            SeriesCard(
                id = it.id, url = "", title = it.title, fullTitle = it.title, posterUrl = it.posterUrl,
                dub = true, sub = false, episodeRangeText = "${it.episodes.size} ตอน",
            )
        }
        try {
            _state.value = SearchState.Done(local + c.client.search(q))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val k = (e as? AnimeSevenException)?.kind
            if (local.isNotEmpty()) {
                _state.value = SearchState.Done(local)
                return
            }
            _state.value = SearchState.Failed(
                if (k == ErrorKind.Blocked) "เว็บกันการค้นหาอยู่ ลองใหม่อีกครั้ง" else errorText(e),
            )
        }
    }

    /** Stats `search`: Enter on the keyboard, or opening a result. The same query within 60 s is logged once. */
    fun logSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        c.stats.logSearch(q, (state.value as? SearchState.Done)?.cards?.size ?: 0)
    }

    fun retry() {
        retryTick.value = retryTick.value + 1
    }

    fun retryIdle() {
        _idle.value = IdleCards.Loading
        viewModelScope.launch {
            try {
                _idle.value = IdleCards.Ready(c.client.home())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _idle.value = IdleCards.Failed(errorText(e))
            }
        }
    }
}
