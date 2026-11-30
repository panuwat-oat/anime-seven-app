package local.animeseven.ui.series

import local.animeseven.download.EpState
import local.animeseven.download.EpStatus

/** Badge shown in the top-left corner of an episode cell. */
enum class CellMark { None, AutoDone, ManualDone, Downloading, Queued, Paused, Failed }

/** Pure helpers of the episode-select mode (no Compose, unit tested). */
object DownloadSelection {
    fun markOf(st: EpStatus?): CellMark = when {
        st == null -> CellMark.None
        st.state == EpState.Done -> if (st.manual) CellMark.ManualDone else CellMark.AutoDone
        st.state == EpState.Downloading -> CellMark.Downloading
        st.state == EpState.Queued -> CellMark.Queued
        st.state == EpState.Paused -> CellMark.Paused
        else -> CellMark.Failed
    }

    /** Only episodes with no status, or a failed one (= retry), can be ticked. */
    fun selectable(st: EpStatus?): Boolean = st == null || st.state == EpState.Failed

    /** Done / queued / downloading / paused cells are greyed out and ignore taps in select mode. */
    fun disabled(st: EpStatus?): Boolean = !selectable(st)

    /** "5 ตอนถัดไป": the first [n] selectable episodes after [current]. */
    fun nextEpisodes(all: List<Int>, current: Int, n: Int, status: (Int) -> EpStatus?): List<Int> =
        all.sorted().filter { it > current && selectable(status(it)) }.take(n)

    /** "ที่ยังไม่ดูทั้งหมด": every selectable episode not in [watched]. */
    fun unwatched(all: List<Int>, watched: Set<Int>, status: (Int) -> EpStatus?): List<Int> =
        all.sorted().filter { it !in watched && selectable(status(it)) }

    /** "เลือกทั้งหน้า": every selectable episode of the current tab. */
    fun page(tab: List<Int>, status: (Int) -> EpStatus?): List<Int> = tab.filter { selectable(status(it)) }

    /** Tick all of [candidates], or untick them when they are all ticked already. */
    fun toggleAll(selected: Set<Int>, candidates: List<Int>): Set<Int> =
        if (candidates.isNotEmpty() && selected.containsAll(candidates)) selected - candidates.toSet()
        else selected + candidates

    fun toggle(selected: Set<Int>, ep: Int): Set<Int> = if (ep in selected) selected - ep else selected + ep

    /** Ticks that are still valid after statuses changed (an episode that started downloading drops out). */
    fun prune(selected: Set<Int>, status: (Int) -> EpStatus?): Set<Int> = selected.filter { selectable(status(it)) }.toSet()
}
