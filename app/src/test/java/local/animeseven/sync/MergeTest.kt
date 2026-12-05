package local.animeseven.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MergeTest {
    private fun h(json: String) = parseHistory(json)
    private fun j(json: String) = Json.parseToJsonElement(json) as JsonObject

    @Test fun newerWinsWatchedUnioned() {
        val m = mergeHist(
            h("""{"s":{"ep":5,"updated":1,"watched":[1,2]}}"""),
            h("""{"s":{"ep":7,"updated":2,"watched":[3]}}"""),
        )
        assertEquals(j("""{"ep":7,"updated":2,"watched":[1,2,3]}"""), m["s"]!!.json)
    }

    @Test fun slugOnOneSideKept() {
        val m = mergeHist(h("""{"a":{"updated":1,"watched":[]}}"""), h("""{"b":{"updated":1,"watched":[]}}"""))
        assertEquals(setOf("a", "b"), m.keys)
    }

    @Test fun newerTombstoneWinsOverOldRecord() {
        val m = mergeHist(h("""{"s":{"ep":5,"updated":1,"watched":[1]}}"""), h("""{"s":{"deleted":true,"updated":2}}"""))
        assertEquals(j("""{"deleted":true,"updated":2}"""), m["s"]!!.json)
    }

    @Test fun rewatchedAfterDeleteNewerRecordWins() {
        val m = mergeHist(h("""{"s":{"deleted":true,"updated":2}}"""), h("""{"s":{"ep":1,"updated":3,"watched":[1]}}"""))
        assertEquals(j("""{"ep":1,"updated":3,"watched":[1]}"""), m["s"]!!.json)
    }

    @Test fun inputsNotMutated() {
        val a = h("""{"s":{"updated":2,"watched":[1]}}""")
        val b = h("""{"s":{"updated":1,"watched":[9]}}""")
        val aCopy = h("""{"s":{"updated":2,"watched":[1]}}""")
        mergeHist(a, b)
        assertEquals(aCopy, a)
        assertEquals(listOf(1), a["s"]!!.watched)
    }

    @Test fun newerSkipWinsRegardlessOfWinner() {
        val m = mergeHist(
            h("""{"s":{"ep":5,"updated":9,"watched":[],"skip":{"introEnd":10,"t":1}}}"""),
            h("""{"s":{"ep":6,"updated":1,"watched":[],"skip":{"introEnd":90,"t":5}}}"""),
        )
        assertEquals(5, m["s"]!!.ep)
        assertEquals(JsonPrimitive(90), m["s"]!!.skip!!["introEnd"])
    }

    @Test fun skipSurvivesTombstone() {
        val m = mergeHist(
            h("""{"s":{"ep":5,"updated":1,"watched":[],"skip":{"introEnd":90,"t":1}}}"""),
            h("""{"s":{"deleted":true,"updated":2}}"""),
        )
        assertEquals(j("""{"deleted":true,"updated":2,"skip":{"introEnd":90,"t":1}}"""), m["s"]!!.json)
    }

    @Test fun skipTieKeepsA_andOmittedWhenNone() {
        val m = mergeHist(
            h("""{"s":{"updated":1,"watched":[],"skip":{"introEnd":1,"t":3}},"n":{"updated":1,"watched":[]}}"""),
            h("""{"s":{"updated":2,"watched":[],"skip":{"introEnd":2,"t":3}},"n":{"updated":2,"watched":[]}}"""),
        )
        assertEquals(JsonPrimitive(1), m["s"]!!.skip!!["introEnd"])
        assertFalse(m["n"]!!.json.containsKey("skip"))
    }

    @Test fun fixtureRoundTripKeepsAllFields() {
        val text = File("src/test/resources/fixtures/gist-history.json").readText()
        val parsed = parseHistory(text)
        assertEquals(Json.parseToJsonElement(text), historyToJson(parsed))
        assertEquals(Json.parseToJsonElement(text), Json.parseToJsonElement(historyToString(parsed)))
        val r = parsed["sample-show"]!!
        assertEquals(7, r.ep)
        assertEquals(300.0, r.pos, 0.0)
        assertEquals(listOf(1, 2, 4, 5, 6), r.watched)
        // merge with itself is stable
        assertEquals(parsed, mergeHist(parsed, parsed))
    }

    @Test fun unknownFieldsSurviveMergeAndUpdate() {
        val a = h("""{"s":{"ep":1,"updated":2,"watched":[1],"future":{"x":[1,2]}}}""")
        val m = mergeHist(a, h("""{"s":{"ep":1,"updated":1,"watched":[2]}}"""))
        assertEquals(j("""{"x":[1,2]}"""), m["s"]!!.json["future"])
        val u = updateRecord(m, "s", mapOf("pos" to num(12.5)), 99)
        assertEquals(j("""{"x":[1,2]}"""), u["s"]!!.json["future"])
        assertEquals(99L, u["s"]!!.updated)
    }

    @Test fun updateRecordUnchangedKeepsUpdated() {
        val a = updateRecord(emptyMap(), "s", mapOf("ep" to num(3), "pos" to num(10.0)), 5)
        val b = updateRecord(a, "s", mapOf("ep" to num(3), "pos" to num(10.0)), 99)
        assertEquals(a, b)
        assertEquals(5L, b["s"]!!.updated)
        val c = updateRecord(b, "s", mapOf("pos" to num(11.0)), 100)
        assertEquals(100L, c["s"]!!.updated)
    }

    @Test fun resumeTargetCases() {
        val finished = Record(j("""{"ep":5,"url":"u5","pos":100,"done":true,"nextUrl":"u6"}"""))
        assertEquals(ResumeTarget(6, "u6", 0.0), resumeTarget(finished))
        val doneNoNext = Record(j("""{"ep":5,"url":"u5","pos":100,"done":true}"""))
        assertEquals(ResumeTarget(5, "u5", 0.0), resumeTarget(doneNoNext))
        val partial = Record(j("""{"ep":5,"url":"u5","pos":100.5,"done":false,"nextUrl":"u6"}"""))
        assertEquals(ResumeTarget(5, "u5", 100.5), resumeTarget(partial))
    }

    @Test fun skipForDefaultBuiltinOverride() {
        assertEquals(SkipTimes(0.0, 0.0), skipFor("unknown", null))
        assertEquals(SkipTimes(140.0, 180.0), skipFor("swallowed-star", null))
        val r = Record(j("""{"updated":1,"watched":[],"skip":{"introEnd":95,"t":1}}"""))
        assertEquals(SkipTimes(95.0, 180.0), skipFor("swallowed-star", r))
        assertEquals(SkipTimes(95.0, 0.0), skipFor("other", r))
        val tomb = Record(j("""{"deleted":true,"updated":1,"skip":{"outroSkip":30,"t":1}}"""))
        assertEquals(SkipTimes(140.0, 30.0), skipFor("swallowed-star", tomb))
    }

    @Test fun mutationsMatchUserscript() {
        var hh = updateRecord(emptyMap(), "s", mapOf("ep" to num(3), "pos" to num(10.0)), 5)
        assertEquals(j("""{"watched":[],"ep":3,"pos":10,"updated":5}"""), hh["s"]!!.json)
        hh = markWatchedIn(hh, "s", 2)
        hh = markWatchedIn(hh, "s", 2)
        assertEquals(listOf(2), hh["s"]!!.watched)
        assertEquals(5L, hh["s"]!!.updated) // markWatched does not bump updated
        assertEquals(emptyMap<String, Record>(), markWatchedIn(emptyMap(), "x", 1))

        hh = setSkipIn(hh, "s", 50.0, null, 7)
        assertEquals(j("""{"introEnd":50,"outroSkip":0,"t":7}"""), hh["s"]!!.skip)
        hh = deleteIn(hh, "s", 8)
        assertEquals(j("""{"deleted":true,"updated":8,"skip":{"introEnd":50,"outroSkip":0,"t":7}}"""), hh["s"]!!.json)
        assertEquals(emptyMap<String, Record>(), markWatchedIn(mapOf("t" to hh["s"]!!), "t", 1).filterKeys { false })
        // update after tombstone: fresh record, skip kept, old watched not resurrected
        hh = updateRecord(hh, "s", mapOf("ep" to num(1)), 9)
        assertEquals(listOf<Int>(), hh["s"]!!.watched)
        assertFalse(hh["s"]!!.deleted)
        assertEquals(JsonPrimitive(50), hh["s"]!!.skip!!["introEnd"])
        // setSkip on missing slug creates {watched:[],updated}
        val c = setSkipIn(emptyMap(), "n", null, 20.0, 3)
        assertEquals(JsonArray(emptyList()), c["n"]!!.json["watched"])
        assertEquals(3L, c["n"]!!.updated)
        assertNull(c["n"]!!.json["deleted"])
        assertTrue(c["n"]!!.skip!!.containsKey("t"))
    }

    @Test fun storePersistsAtomicallyAndReloads() {
        val dir = java.nio.file.Files.createTempDirectory("hs").toFile()
        val f = File(dir, "history.json")
        val s = HistoryStore(f)
        s.update("a", mapOf("ep" to num(2)))
        s.markWatched("a", 1)
        s.setSkip("a", 10.0, 20.0)
        val s2 = HistoryStore(f)
        assertEquals(s.history.value, s2.history.value)
        assertEquals(SkipTimes(10.0, 20.0), s2.skipFor("a"))
        s2.delete("a")
        assertTrue(HistoryStore(f).history.value["a"]!!.deleted)
        assertFalse(File(dir, "history.json.tmp").exists())
        dir.deleteRecursively()
    }
}
