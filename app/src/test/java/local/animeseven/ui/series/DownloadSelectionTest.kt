package local.animeseven.ui.series

import local.animeseven.download.EpState
import local.animeseven.download.EpStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSelectionTest {
    private val all = (236..250).toList()
    private val status = mapOf(
        239 to EpStatus(EpState.Done),
        240 to EpStatus(EpState.Done),
        241 to EpStatus(EpState.Done),
        242 to EpStatus(EpState.Downloading),
        243 to EpStatus(EpState.Queued, manual = true),
        244 to EpStatus(EpState.Done, manual = true),
        245 to EpStatus(EpState.Failed, manual = true),
        247 to EpStatus(EpState.Paused, manual = true),
    )
    private val st: (Int) -> EpStatus? = { status[it] }

    @Test fun selectable_onlyNoStatusOrFailed() {
        assertTrue(DownloadSelection.selectable(null))
        assertTrue(DownloadSelection.selectable(EpStatus(EpState.Failed)))
        for (s in listOf(EpState.Done, EpState.Queued, EpState.Downloading, EpState.Paused)) {
            assertTrue(DownloadSelection.disabled(EpStatus(s)))
        }
        assertFalse(DownloadSelection.disabled(null))
    }

    @Test fun nextFive_afterCurrentSkippingDisabledKeepsFailed() {
        // current 241: 242,243,244 disabled, 245 failed (ok), 246, 248, 249, 250 free (247 paused)
        assertEquals(listOf(245, 246, 248, 249, 250), DownloadSelection.nextEpisodes(all, 241, 5, st))
        assertEquals(listOf(249, 250), DownloadSelection.nextEpisodes(all, 248, 5, st))
        assertEquals(emptyList<Int>(), DownloadSelection.nextEpisodes(all, 250, 5, st))
    }

    @Test fun unwatched_excludesWatchedAndDisabled() {
        val watched = setOf(236, 237, 245)
        assertEquals(listOf(238, 246, 248, 249, 250), DownloadSelection.unwatched(all, watched, st))
    }

    @Test fun page_isSelectableOfTab() {
        assertEquals(listOf(236, 237, 238), DownloadSelection.page(listOf(236, 237, 238, 239, 240), st))
    }

    @Test fun toggleAll_ticksThenUnticks() {
        val page = listOf(236, 237, 238)
        val on = DownloadSelection.toggleAll(setOf(250), page)
        assertEquals(setOf(236, 237, 238, 250), on)
        assertEquals(setOf(250), DownloadSelection.toggleAll(on, page))
        assertEquals(setOf(236), DownloadSelection.toggle(emptySet(), 236))
        assertEquals(emptySet<Int>(), DownloadSelection.toggle(setOf(236), 236))
    }

    @Test fun prune_dropsEpisodesThatStartedDownloading() {
        assertEquals(setOf(236, 245), DownloadSelection.prune(setOf(236, 242, 245), st))
    }

    @Test fun marks() {
        assertEquals(CellMark.None, DownloadSelection.markOf(null))
        assertEquals(CellMark.AutoDone, DownloadSelection.markOf(status[239]))
        assertEquals(CellMark.ManualDone, DownloadSelection.markOf(status[244]))
        assertEquals(CellMark.Downloading, DownloadSelection.markOf(status[242]))
        assertEquals(CellMark.Queued, DownloadSelection.markOf(status[243]))
        assertEquals(CellMark.Paused, DownloadSelection.markOf(status[247]))
        assertEquals(CellMark.Failed, DownloadSelection.markOf(status[245]))
    }
}
