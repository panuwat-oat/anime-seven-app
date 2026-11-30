package local.animeseven.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import local.animeseven.AppContainer
import local.animeseven.data.SeriesCard
import local.animeseven.data.FairyCatalog
import local.animeseven.data.FourHdCatalog
import local.animeseven.data.YtCatalog
import local.animeseven.data.SeriesDetail
import local.animeseven.sync.Record
import local.animeseven.ui.SeriesCache
import local.animeseven.ui.errorText
import local.animeseven.ui.seriesIdOf

/** One history entry that is shown on the home screen. */
data class Entry(val slug: String, val record: Record, val seriesId: Int?)

sealed interface WebState {
    data object Loading : WebState
    data class Ready(val cards: List<SeriesCard>) : WebState
    data class Error(val message: String) : WebState
}

private fun entriesOf(h: Map<String, Record>): List<Entry> =
    h.entries.filter { !it.value.deleted }
        .sortedByDescending { it.value.updated }
        .map { Entry(it.key, it.value, seriesIdOf(it.value.seriesUrl) ?: YtCatalog.idForSlug(it.key) ?: FourHdCatalog.idForSlug(it.key) ?: FairyCatalog.idForSlug(it.key)) }

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    val entries: StateFlow<List<Entry>> = c.history.history
        .map(::entriesOf)
        .stateIn(viewModelScope, SharingStarted.Eagerly, entriesOf(c.history.history.value))

    private val _web = MutableStateFlow<WebState>(WebState.Loading)
    val web: StateFlow<WebState> = _web.asStateFlow()

    /** Series pages fetched for posters / dub flag, by series id. */
    private val _details = MutableStateFlow<Map<Int, SeriesDetail>>(emptyMap())
    val details: StateFlow<Map<Int, SeriesDetail>> = _details.asStateFlow()

    init {
        loadWeb()
        viewModelScope.launch {
            entries.collectLatest { list ->
                for (e in list.take(24)) {
                    val id = e.seriesId ?: continue
                    if (id in _details.value) continue
                    try {
                        val d = SeriesCache.get(c.client, id)
                        _details.value = _details.value + (id to d)
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (_: Exception) {
                        // poster stays a dark surface; retried on next resume
                    }
                }
            }
        }
    }

    fun loadWeb() {
        if (_web.value is WebState.Error) _web.value = WebState.Loading
        viewModelScope.launch {
            try {
                _web.value = WebState.Ready(c.client.home())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _web.value = WebState.Error(errorText(e))
            }
        }
    }

    /** Called on every ON_RESUME: pull the gist (other devices may have moved on). */
    fun onResume() {
        pull()
        if (_web.value is WebState.Error) loadWeb()
    }

    fun pull() {
        c.scope.launch {
            try {
                c.gist.pull()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // reflected in gist.state (Error) -> toast with retry
            }
        }
    }
}
