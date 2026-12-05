package local.animeseven.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.animeseven.AppContainer
import local.animeseven.stats.StatsRange
import local.animeseven.stats.StatsResult
import local.animeseven.stats.computeStats
import java.util.TimeZone

data class StatsUi(
    val range: StatsRange = StatsRange.D7,
    val result: StatsResult? = null,
    val collecting: Boolean = true,
)

/** Computes the stats from the local event log and fills in missing AniList genres lazily, one series at a time. */
class StatsViewModel(private val c: AppContainer) : ViewModel() {
    private val _ui = MutableStateFlow(StatsUi(collecting = c.stats.collecting.value))
    val ui: StateFlow<StatsUi> = _ui.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch { c.stats.collecting.collect { on -> _ui.update { it.copy(collecting = on) } } }
        refresh()
    }

    fun setRange(r: StatsRange) {
        if (r == _ui.value.range) return
        _ui.update { it.copy(range = r) }
        refresh()
    }

    /** Recomputes now; then looks up the genres that are still unknown and recomputes after each answer. */
    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            val range = _ui.value.range
            var r = compute(range)
            _ui.update { it.copy(result = r) }
            val tried = HashSet<String>()
            while (true) {
                val next = r.unknownGenreSeries.firstOrNull { it !in tried && c.genres.needsFetch(it, r.seriesTitles[it] ?: it) } ?: break
                tried.add(next)
                try {
                    c.genres.fetch(next, r.seriesTitles[next] ?: next)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    break // offline / rate limited: the next visit tries again
                }
                r = compute(range)
                _ui.update { it.copy(result = r) }
                delay(400) // AniList allows about 90 requests a minute
            }
        }
    }

    private suspend fun compute(range: StatsRange): StatsResult = withContext(Dispatchers.Default) {
        val now = System.currentTimeMillis()
        computeStats(
            c.stats.allEvents(), range, now, TimeZone.getDefault().getOffset(now) / 60_000,
            genresOf = c.genres::genresOf,
            titleFallback = { c.history.history.value[it]?.title },
        )
    }
}
