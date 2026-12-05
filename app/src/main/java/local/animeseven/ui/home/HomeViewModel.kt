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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import android.os.SystemClock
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
import local.animeseven.ui.splitTitle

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
        .map { Entry(it.key, it.value, historySeriesId(it.key, it.value.seriesUrl)) }

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    val entries: StateFlow<List<Entry>> = c.history.history
        .map(::entriesOf)
        .stateIn(viewModelScope, SharingStarted.Eagerly, entriesOf(c.history.history.value))

    private val _web = MutableStateFlow<WebState>(WebState.Loading)
    val web: StateFlow<WebState> = _web.asStateFlow()

    /** Series pages fetched for posters / dub flag, by series id. */
    private val _details = MutableStateFlow<Map<Int, SeriesDetail>>(emptyMap())
    val details: StateFlow<Map<Int, SeriesDetail>> = _details.asStateFlow()

    /** New-episode bookkeeping of this device (badge counts come from it). */
    val newEps: StateFlow<Map<String, NewEpState>> = c.newEps.state

    private val _toast = MutableStateFlow<NewEpToast?>(null)
    val toast: StateFlow<NewEpToast?> = _toast.asStateFlow()
    fun dismissToast() { _toast.value = null }

    private var lastCheck = 0L
    private var checking = false

    /**
     * Looks for new episodes of the first 24 series of the history (fresh fetch, 3 at a time), at most once per
     * 10 minutes. Called when the home screen opens and on every resume; no background work.
     */
    fun checkNewEpisodes() {
        val now = SystemClock.elapsedRealtime()
        if (checking || (lastCheck != 0L && now - lastCheck < CHECK_EVERY_MS)) return
        val targets = entries.value.filter { !it.record.finished && it.seriesId != null }.take(24)
        if (targets.isEmpty()) return // history not pulled yet: do not use up the 10 minutes
        checking = true
        lastCheck = now
        viewModelScope.launch {
            try {
                val gate = Semaphore(3)
                targets.map { e ->
                    async {
                        gate.withPermit {
                            try {
                                val latest = SeriesCache.fetch(c.client, e.seriesId!!).episodes.maxOfOrNull { it.ep } ?: 0
                                if (latest > 0) c.newEps.fetched(e.slug, latest)
                            } catch (ex: CancellationException) {
                                throw ex
                            } catch (_: Exception) {
                                // this series is simply skipped until the next check
                            }
                        }
                    }
                }.awaitAll()
                announce()
            } finally {
                checking = false
            }
        }
    }

    private fun announce() {
        val state = c.newEps.state.value
        val items = toastItems(
            entries.value.map { e ->
                NewEpInput(e.slug, e.record, state[e.slug], splitTitle(e.record.title ?: e.slug).first, sourceName(feedSourceOf(e.seriesId)))
            },
        )
        val t = toastOf(items) ?: return
        c.newEps.markToasted(t.slugs)
        _toast.value = t
    }

    init {
        loadWeb()
        checkNewEpisodes()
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
        checkNewEpisodes()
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

    private companion object {
        const val CHECK_EVERY_MS = 10 * 60_000L
    }
}
