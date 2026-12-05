package local.animeseven.ui.series

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import local.animeseven.AppContainer
import local.animeseven.data.SeriesDetail
import local.animeseven.ui.SeriesCache
import local.animeseven.ui.errorText
import local.animeseven.ui.home.historySeriesId

class SeriesViewModel(private val c: AppContainer, private val id: Int) : ViewModel() {
    sealed interface Ui {
        data object Loading : Ui
        data class Error(val message: String) : Ui
        data class Ready(val detail: SeriesDetail) : Ui
    }

    private val _ui = MutableStateFlow<Ui>(SeriesCache.peek(id)?.let { Ui.Ready(it) } ?: Ui.Loading)
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    init {
        load()
    }

    private var openLogged = false

    /** Stats `open_series`: once per page, when the user opened it on purpose (not for the auto-shown pane). */
    fun noteOpened(d: SeriesDetail) {
        if (openLogged || d.slug.isEmpty()) return
        openLogged = true
        c.stats.emit(
            "open_series",
            linkedMapOf("slug" to kotlinx.serialization.json.JsonPrimitive(d.slug), "title" to kotlinx.serialization.json.JsonPrimitive(d.title)),
        )
    }

    /**
     * Opening the series page clears its new-episode badge (baseline = latest episode). Called by [SeriesPane] only when the
     * user opened the page on purpose (not for the pane the unfolded home shows on its own).
     */
    fun acknowledgeNewEpisodes(d: SeriesDetail) {
        val latest = d.episodes.maxOfOrNull { it.ep } ?: return
        val slugs = c.history.history.value.filter { (slug, r) -> !r.deleted && historySeriesId(slug, r.seriesUrl) == id }.keys
        if (slugs.isNotEmpty()) c.newEps.acknowledge(slugs, latest)
    }

    /** Shows the cached page at once (if any) and refreshes it from the web. */
    fun load() {
        if (_ui.value is Ui.Error) _ui.value = Ui.Loading
        viewModelScope.launch {
            try {
                val d = SeriesCache.fetch(c.client, id)
                _ui.value = Ui.Ready(d)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_ui.value !is Ui.Ready) _ui.value = Ui.Error(errorText(e))
            }
        }
    }
}
