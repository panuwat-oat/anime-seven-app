package local.animeseven.download

import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import local.animeseven.data.Episode
import local.animeseven.sync.Record
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class ManualDownloadTest {
    private val now = 1_000_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    // --- EpStatus json -------------------------------------------------------------------------

    @Test fun epStatus_roundTripKeepsManualFields() {
        val m = mapOf(
            "ss#244" to EpStatus(
                EpState.Done, bytes = 352_000_000, percent = 100f, updatedMs = 5, playId = 9, url = "u",
                manual = true, allowMetered = true, seriesId = 3113, seriesTitle = "Swallowed Star", poster = "p.jpg", error = "x", offlineUri = "https://cat.example/o/1/v/2",
            ),
            "ss#245" to EpStatus(EpState.Paused, manual = true),
            "ss#246" to EpStatus(EpState.Failed, manual = true, error = "เน็ตหลุด"),
        )
        assertEquals(m, PrefetchStatus.decode(PrefetchStatus.encode(m)))
    }

    @Test fun epStatus_oldFileWithoutNewFieldsStillLoads() {
        val old = "{\"a#1\":{\"state\":\"done\",\"bytes\":123,\"percent\":100.0,\"updatedMs\":7,\"playId\":5,\"url\":\"u\"}," +
            "\"a#2\":{\"state\":\"downloading\",\"bytes\":1,\"percent\":2.0,\"updatedMs\":8,\"playId\":6}}"
        val r = PrefetchStatus.decode(old)
        assertEquals(EpStatus(EpState.Done, 123, 100f, 7, 5, "u"), r["a#1"])
        assertFalse(r["a#1"]!!.manual)
        assertEquals(0, r["a#1"]!!.seriesId)
        assertEquals("", r["a#1"]!!.error)
        // a process death mid-download only queues it again
        assertEquals(EpState.Queued, r["a#2"]!!.state)
    }

    @Test fun epStatus_brokenFileIsEmpty() {
        assertTrue(PrefetchStatus.decode("not json").isEmpty())
    }

    // --- planner / evict ignore manual -----------------------------------------------------------

    private fun rec(ep: Int, done: Boolean, watched: List<Int> = emptyList()): Record {
        val m = LinkedHashMap<String, JsonElement>()
        m["updated"] = JsonPrimitive(now - day)
        m["ep"] = JsonPrimitive(ep)
        m["done"] = JsonPrimitive(done)
        m["seriesUrl"] = JsonPrimitive("https://www.anime-seven.com/1/")
        m["watched"] = JsonArray(watched.map { JsonPrimitive(it) })
        return Record(JsonObject(m))
    }

    @Test fun plan_excludesManualEpisodes() {
        val h = mapOf("a" to rec(5, true, listOf(5)))
        val eps = (1..20).map { Episode(it, 1000L + it, "u$it") }
        val p = PrefetchPlanner.plan(h, mapOf("a" to eps), now) { _, ep -> ep == 6 }
        assertEquals(listOf(7, 8), p.map { it.ep })
    }

    @Test fun autoHeld_skipsManualAndUnfinished() {
        val s = mapOf(
            "a#1" to EpStatus(EpState.Done),
            "a#2" to EpStatus(EpState.Done, manual = true),
            "a#3" to EpStatus(EpState.Queued),
            "a#4" to EpStatus(EpState.Failed, manual = true),
        )
        assertEquals(listOf("a" to 1), PrefetchPlanner.autoHeld(s))
    }

    @Test fun evictable_neverReturnsManualEpisode() {
        val h = mapOf("a" to rec(8, true, listOf(1, 2, 3, 4, 5, 6, 7, 8)))
        val s = mapOf(
            "a#1" to EpStatus(EpState.Done),
            "a#2" to EpStatus(EpState.Done, manual = true),
            "a#3" to EpStatus(EpState.Done),
        )
        assertEquals(listOf("a" to 1, "a" to 3), PrefetchPlanner.evictable(h, PrefetchPlanner.autoHeld(s)))
    }

    // --- queue / budget --------------------------------------------------------------------------

    @Test fun queue_oldestFirstAndMeteredRules() {
        val s = mapOf(
            "a#2" to EpStatus(EpState.Queued, updatedMs = 20, manual = true),
            "a#1" to EpStatus(EpState.Queued, updatedMs = 10, manual = true, allowMetered = false),
            "a#3" to EpStatus(EpState.Queued, updatedMs = 30, manual = true, allowMetered = true),
            "a#4" to EpStatus(EpState.Queued, updatedMs = 5),          // automatic: not ours
            "a#5" to EpStatus(EpState.Paused, updatedMs = 1, manual = true),
        )
        assertEquals("a#1", ManualQueue.next(s, metered = false, prefMetered = false))
        // on mobile data only items that may use it run
        assertEquals("a#3", ManualQueue.next(s, metered = true, prefMetered = false))
        // pref on = everything may
        assertEquals("a#1", ManualQueue.next(s, metered = true, prefMetered = true))
        assertNull(ManualQueue.next(mapOf("a#1" to EpStatus(EpState.Queued, manual = true)), metered = true, prefMetered = false))
        assertTrue(ManualQueue.needsAnyNetwork(listOf(EpStatus(EpState.Queued, allowMetered = true)), false))
        assertFalse(ManualQueue.needsAnyNetwork(listOf(EpStatus(EpState.Queued)), false))
        assertTrue(ManualQueue.needsAnyNetwork(emptyList(), true))
    }

    @Test fun budget_estimateAndFits() {
        assertEquals(4 * EST_BYTES_PER_EP, DownloadBudget.estimate(4))
        val gb = 1024L * 1024 * 1024
        assertTrue(DownloadBudget.fits(0, 4, 25 * gb, 18 * gb))
        // cap full of manual downloads -> refused
        assertFalse(DownloadBudget.fits(25 * gb - EST_BYTES_PER_EP, 2, 25 * gb, 100 * gb))
        // not enough free disk -> refused
        assertFalse(DownloadBudget.fits(0, 4, 25 * gb, EST_BYTES_PER_EP))
    }

    @Test fun budget_manualBytesCountsUnfinishedByEstimate() {
        val s = listOf(
            EpStatus(EpState.Done, bytes = 100, manual = true),
            EpStatus(EpState.Queued, manual = true),
            EpStatus(EpState.Failed, manual = true),
            EpStatus(EpState.Done, bytes = 999),                       // automatic
        )
        assertEquals(100 + EST_BYTES_PER_EP, DownloadBudget.manualBytes(s))
        assertEquals(100L, DownloadBudget.doneBytes(s, manual = true))
        assertEquals(999L, DownloadBudget.doneBytes(s, manual = false))
    }

    @Test fun budget_format() {
        assertEquals("352 MB", DownloadBudget.format(352L * 1024 * 1024))
        assertEquals("1.4 GB", DownloadBudget.format(1_503_238_554L))
    }

    // --- pins ------------------------------------------------------------------------------------

    @Test fun pinStore_pinUnpinAndCodec() {
        val p = PinStore(null)
        assertFalse(p.isPinned("k1"))
        p.pin("a", 1, listOf("k1", "k2"))
        p.pin("a", 2, listOf("k3"))
        assertTrue(p.isPinned("k1") && p.isPinned("k3"))
        assertEquals(setOf("k1", "k2"), p.keysOf("a", 1))
        p.unpin("a", 1)
        assertFalse(p.isPinned("k1"))
        assertTrue(p.isPinned("k3"))
        val m = mapOf("a#2" to setOf("k3"), "b#7" to setOf("x", "y"))
        assertEquals(m, PinStore.decode(PinStore.encode(m)))
        assertTrue(PinStore.decode("garbage").isEmpty())
    }

    // --- evictor ---------------------------------------------------------------------------------

    private fun span(key: String, pos: Long, len: Long, touched: Long) = CacheSpan(key, pos, len, touched, null)

    private fun harness(max: Long, pinned: Set<String>): Triple<PinnedLruEvictor, Cache, MutableList<CacheSpan>> {
        val removed = ArrayList<CacheSpan>()
        lateinit var cache: Cache
        val ev = PinnedLruEvictor(max) { it in pinned }
        cache = Proxy.newProxyInstance(Cache::class.java.classLoader, arrayOf(Cache::class.java)) { _, m, args ->
            if (m.name == "removeSpan") {
                val s = args[0] as CacheSpan
                removed += s
                ev.onSpanRemoved(cache, s)
            }
            null
        } as Cache
        return Triple(ev, cache, removed)
    }

    @Test fun evictor_dropsOldestUnpinnedFirst() {
        val (ev, cache, removed) = harness(100, emptySet())
        ev.onSpanAdded(cache, span("a", 0, 40, 1))
        ev.onSpanAdded(cache, span("b", 0, 40, 2))
        ev.onSpanAdded(cache, span("c", 0, 40, 3))   // 120 > 100 -> oldest goes
        assertEquals(listOf("a"), removed.map { it.key })
    }

    @Test fun evictor_neverEvictsPinnedSpans() {
        val (ev, cache, removed) = harness(100, setOf("keep"))
        ev.onSpanAdded(cache, span("keep", 0, 60, 1))          // oldest, but pinned
        ev.onSpanAdded(cache, span("x", 0, 30, 2))
        ev.onSpanAdded(cache, span("y", 0, 30, 3))             // 120 -> must drop x, not keep
        assertEquals(listOf("x"), removed.map { it.key })
        ev.onSpanAdded(cache, span("z", 0, 60, 4))             // 150 -> drops y, then z (only unpinned left)
        assertTrue(removed.none { it.key == "keep" })
    }

    @Test fun evictor_staysOverLimitWhenOnlyPinnedRemain() {
        val (ev, cache, removed) = harness(50, setOf("p"))
        ev.onSpanAdded(cache, span("p", 0, 40, 1))
        ev.onSpanAdded(cache, span("p", 40, 40, 2))            // 80 > 50, everything pinned: no loop, no removal
        assertTrue(removed.isEmpty())
    }

    @Test fun evictor_touchReordersOthers() {
        val (ev, cache, removed) = harness(100, emptySet())
        val a = span("a", 0, 40, 1)
        ev.onSpanAdded(cache, a)
        ev.onSpanAdded(cache, span("b", 0, 40, 2))
        ev.onSpanTouched(cache, a, span("a", 0, 40, 3))        // a is now the newest
        ev.onSpanAdded(cache, span("c", 0, 40, 4))
        assertEquals(listOf("b"), removed.map { it.key })
    }

    @Test
    fun perEpEstimateUsesDoneAverageThenSourceDefault() {
        val mb = 1024L * 1024
        val s = mapOf(
            "4hd-x#1" to EpStatus(EpState.Done, bytes = 800 * mb),
            "4hd-x#2" to EpStatus(EpState.Done, bytes = 600 * mb),
            "4hd-x#3" to EpStatus(EpState.Queued),
            "other#1" to EpStatus(EpState.Done, bytes = 100 * mb),
        )
        assertEquals(700 * mb, DownloadBudget.perEp("4hd-x", s))
        assertEquals(EST_BYTES_PER_EP_4HD, DownloadBudget.perEp("4hd-y", s))
        assertEquals(EST_BYTES_PER_EP, DownloadBudget.perEp("swallowed-star", s))
        assertEquals(2 * 700 * mb, DownloadBudget.estimate(2, 700 * mb))
    }
}
