package local.animeseven.stats

import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class StatsStoreTest {
    private lateinit var root: File
    private var now = 1796446800000L // 2026-12-05

    @Before fun setUp() { root = Files.createTempDirectory("stats").toFile() }
    @After fun tearDown() { root.deleteRecursively() }

    private fun store() = StatsStore(File(root, "events"), File(root, "state.json"), { now })

    @Test fun emitBuildsIdsAndPersistsAfterFlush() {
        val s = store()
        val e1 = s.emitEp("watch", "frieren", 3, mapOf("sec" to JsonPrimitive(60), "rate" to JsonPrimitive(1.5)))!!
        now += 1000
        val e2 = s.emit("open_series", mapOf("slug" to JsonPrimitive("frieren"), "title" to JsonPrimitive("Frieren")))!!
        assertTrue(Regex("a-[a-z0-9]{4}").matches(s.deviceId))
        assertEquals("${s.deviceId}-${e1.t}-1", e1.id)
        assertEquals("${s.deviceId}-${e2.t}-2", e2.id)
        s.flush()
        assertTrue(File(root, "events/2026-12.jsonl").readText().lines().filter { it.isNotEmpty() }.size == 2)

        val again = store()
        assertEquals(s.deviceId, again.deviceId) // install id is kept
        assertEquals(listOf(e1.id, e2.id), again.allEvents().map { it.id })
        assertEquals(setOf("2026-12"), again.dirtySnapshot().keys) // still to be pushed
    }

    @Test fun monthFilesFollowUtcMonthOfT() {
        val s = store()
        now = 1796083199999L // 2026-11-30 23:59:59.999 UTC
        s.emit("pause")
        now = 1796083200000L
        s.emit("pause")
        s.flush()
        assertTrue(File(root, "events/2026-11.jsonl").exists())
        assertTrue(File(root, "events/2026-12.jsonl").exists())
    }

    @Test fun collectingOffOnlyLogsConfigClearAndGenres() {
        val s = store()
        s.setCollecting(false)
        assertFalse(s.collecting.value)
        assertNull(s.emitEp("watch", "x", 1, mapOf("sec" to JsonPrimitive(60))))
        assertNull(s.emit("search"))
        s.setGenres("x", listOf("ตลก"))
        assertEquals(listOf("config", "genre_set"), s.allEvents().map { it.type })
        s.setCollecting(true)
        assertTrue(s.collecting.value)
        assertTrue(s.emitEp("watch", "x", 1, mapOf("sec" to JsonPrimitive(60))) != null)
    }

    @Test fun collectingStateIsRestoredFromTheLogOnRestart() {
        val s = store()
        s.setCollecting(false)
        s.flush()
        assertFalse(store().collecting.value)
    }

    @Test fun searchWithinSixtySecondsIsLoggedOnce() {
        val s = store()
        assertTrue(s.logSearch("Frieren", 3) != null)
        now += 30_000
        assertNull(s.logSearch("frieren ", 3))
        now += 31_000
        assertTrue(s.logSearch("frieren", 3) != null)
        assertNull(s.logSearch("   ", 0))
    }

    @Test fun clearDropsOlderEventsAndKeepsLaterOnes() {
        val s = store()
        s.emit("pause")
        now += 5000
        s.clearAll()
        now += 5000
        s.emit("pause")
        s.flush()
        assertEquals(listOf("clear", "pause"), s.allEvents().map { it.type })
        assertEquals(now - 5000, s.pendingClearT())
        assertEquals(listOf("clear", "pause"), store().allEvents().map { it.type })
    }

    @Test fun clearWhileCollectingOffKeepsItOff() {
        val s = store()
        s.setCollecting(false)
        now += 1000
        s.clearAll()
        assertFalse(s.collecting.value)
        assertEquals(listOf("clear", "config"), s.allEvents().map { it.type })
    }

    @Test fun mergeUnionsByIdAndAppliesARemoteClear() {
        val s = store()
        s.emit("pause")
        val before = s.allEvents().first()
        now += 10_000
        val remote = listOf(
            EventLog.parseLine("""{"id":"d-zz-1","t":${now + 5000},"dev":"d-zz","type":"clear"}""")!!,
            EventLog.parseLine("""{"id":"d-zz-2","t":${now + 6000},"dev":"d-zz","type":"pause"}""")!!,
        )
        assertTrue(s.merge(remote))
        assertFalse(s.merge(remote)) // same ids again: nothing new
        assertFalse(s.allEvents().any { it.id == before.id }) // older than the remote clear
        assertEquals(listOf("clear", "pause"), s.allEvents().map { it.type })
        s.flush()
        assertEquals(listOf("clear", "pause"), store().allEvents().map { it.type })
    }

    @Test fun markPushedKeepsMonthsThatChangedMeanwhile() {
        val s = store()
        s.emit("pause")
        val snap = s.dirtySnapshot()
        s.emit("pause") // another event while the push was running
        s.markPushed(snap)
        assertEquals(setOf("2026-12"), s.dirtySnapshot().keys)
        val snap2 = s.dirtySnapshot()
        s.markPushed(snap2)
        assertTrue(s.dirtySnapshot().isEmpty())
    }

    @Test fun monthContentIsSortedJsonl() {
        val s = store()
        s.emit("pause"); now += 1; s.emit("seek")
        val lines = s.monthContent("2026-12").trim().lines()
        assertEquals(2, lines.size)
        assertEquals("", s.monthContent("2020-01"))
    }
}
