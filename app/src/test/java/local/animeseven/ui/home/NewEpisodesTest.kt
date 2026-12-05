package local.animeseven.ui.home

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import local.animeseven.sync.Record
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewEpisodesTest {
    private fun rec(ep: Int, watched: List<Int> = emptyList(), finished: Boolean = false, deleted: Boolean = false) = Record(
        JsonObject(
            buildMap {
                put("ep", JsonPrimitive(ep))
                put("watched", JsonArray(watched.map { JsonPrimitive(it) }))
                if (finished) put("finished", JsonPrimitive(true))
                if (deleted) put("deleted", JsonPrimitive(true))
            },
        ),
    )

    @Test fun firstFetch_baselineIsLatest_noBadge() {
        val s = afterFetch(null, 232)
        assertEquals(NewEpState(232, 232, 0), s)
        assertEquals(0, newCount(rec(229), s))
    }

    @Test fun noStateYet_noBadge() = assertEquals(0, newCount(rec(229), null))

    @Test fun behindButNothingNewSinceBaseline_noBadge() {
        // watched up to 229 but the site had 232 when first seen: old unwatched episodes do not count
        assertEquals(0, newCount(rec(229), NewEpState(232, 232)))
    }

    @Test fun threeNewEpisodes() {
        val s = afterFetch(NewEpState(232, 232), 235)
        assertEquals(NewEpState(232, 235, 0), s)
        assertEquals(3, newCount(rec(229), s))
    }

    @Test fun partiallyWatchedNewEpisodes() {
        val s = NewEpState(232, 235)
        assertEquals(2, newCount(rec(233, listOf(230, 233)), s))
        assertEquals(0, newCount(rec(235), s))
        // watched list beyond the current episode counts too
        assertEquals(1, newCount(rec(229, listOf(233, 234)), s))
    }

    @Test fun finishedAndDeleted_neverBadge() {
        val s = NewEpState(232, 235)
        assertEquals(0, newCount(rec(229, finished = true), s))
        assertEquals(0, newCount(rec(229, deleted = true), s))
    }

    @Test fun openingTheSeriesPage_acknowledges() {
        val s = acknowledged(NewEpState(232, 235, 235), 235)
        assertEquals(NewEpState(235, 235, 235), s)
        assertEquals(0, newCount(rec(229), s))
        assertEquals(1, newCount(rec(229), afterFetch(s, 236)))
    }

    @Test fun finishedIsClearedOnlyByANewerEpisode() {
        val f = rec(160, watched = listOf(158, 160), finished = true)
        assertFalse(shouldClearFinished(f, 160))
        assertFalse(shouldClearFinished(f, 12))
        assertTrue(shouldClearFinished(f, 161))
        assertFalse(shouldClearFinished(rec(160), 161))
        assertFalse(shouldClearFinished(null, 1))
    }

    private fun input(slug: String, r: Record, s: NewEpState?, title: String = slug) = NewEpInput(slug, r, s, title, "anime-seven")

    @Test fun toast_singleSeries_rangeAndOncePerLatest() {
        val items = toastItems(listOf(input("ss", rec(229), NewEpState(232, 234, 0), "Swallowed Star")))
        val t = toastOf(items)!!
        assertEquals("ตอนใหม่มาแล้ว: Swallowed Star", t.title)
        assertEquals("ตอน 233–234 · anime-seven", t.line)
        assertTrue(t.single)
        // already announced for this latest -> nothing; a newer latest -> announced again
        assertNull(toastOf(toastItems(listOf(input("ss", rec(229), NewEpState(232, 234, 234))))))
        assertEquals("ตอน 235 · anime-seven", toastOf(toastItems(listOf(input("ss", rec(234), NewEpState(232, 235, 234)))))!!.line)
    }

    @Test fun toast_severalSeries_listsTitles_andSkipsFinished() {
        val items = toastItems(
            listOf(
                input("a", rec(1), NewEpState(5, 7), "Alpha"),
                input("b", rec(1), NewEpState(5, 5), "Beta"),
                input("c", rec(1, finished = true), NewEpState(5, 9), "Gamma"),
                input("d", rec(1), NewEpState(2, 3), "Delta"),
            ),
        )
        val t = toastOf(items)!!
        assertEquals("ตอนใหม่ 2 เรื่อง", t.title)
        assertEquals("Alpha, Delta", t.line)
        assertEquals(listOf("a", "d"), t.slugs)
        assertFalse(t.single)
        assertNull(toastOf(emptyList()))
    }

    @Test fun order_newFirstKeepingOrder_finishedLast() {
        val h = listOf(
            HistoryRef("a", 1), HistoryRef("b", 2, newCount = 2), HistoryRef("c", 3, finished = true),
            HistoryRef("d", 4), HistoryRef("e", 5, newCount = 1),
        )
        val keys = buildFeed(HomeFilter.Continue, h, emptyList(), emptyList(), DownloadIndex.Empty).map { it.key }
        assertEquals(listOf("h:b", "h:e", "h:a", "h:d", "h:c"), keys)
    }

    @Test fun prefix() {
        assertEquals("ตอนใหม่ถึงตอน 232", newEpPrefix(3, 232))
        assertNull(newEpPrefix(0, 232))
    }
}
