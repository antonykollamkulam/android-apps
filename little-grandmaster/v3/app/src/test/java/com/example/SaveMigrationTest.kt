package com.example

import com.example.data.MemoryKeyValue
import com.example.data.Progress
import com.example.data.SaveStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Phase 0 / 3.2.0: nothing a family has saved may be lost or crash the app. */
class SaveMigrationTest {
    private fun fixture(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun everyKeyThe311SaveWroteIsStillWritten() {
        val golden = javaClass.classLoader!!.getResource("golden_keys_v311.txt")!!.readText().lines().filter { it.isNotBlank() }
        val now = JSONObject(Progress().toJson())
        val missing = golden.filter { !now.has(it) }
        assertTrue("keys removed or renamed: $missing", missing.isEmpty())
    }
    @Test fun oldFixturesRoundTripWithoutLosingAField() {
        for (n in listOf("v23_progress.json", "v30_progress.json")) {
            val raw = fixture(n)
            val a = Progress.fromJson(raw)
            val b = Progress.fromJson(a.toJson())
            assertEquals(a.toJson(), b.toJson())
            val before = JSONObject(raw); val after = JSONObject(a.toJson())
            for (k in before.keys()) if (k != "note") assertTrue("$n lost $k", after.has(k))   // "note" is a comment in the fixture file
        }
    }
    @Test fun oldSaveGetsSafeNewDefaults() {
        val p = Progress.fromJson(fixture("v30_progress.json"))
        assertEquals(-1, p.dailyLimitMinutes)
        assertEquals("the old pace minutes still apply", p.pace.minutes, p.baseMinutes)
        assertTrue(p.turnAnnounceOn && p.commentary2On)
        assertEquals(0, p.extraLessonsToday)
        assertEquals("", p.openMatch2p)
    }
    @Test fun oldNegativeLessonsTodayBecomesExtraLessons() {
        val o = JSONObject(Progress().toJson()); o.put("lessonsToday", -3)
        val p = Progress.fromJson(o.toString())
        assertEquals(0, p.lessonsToday); assertEquals(3, p.extraLessonsToday)
    }
    @Test fun newFieldsRoundTrip() {
        val p = Progress(); p.dailyLimitMinutes = 40; p.extraLessonsToday = 2; p.turnAnnounceOn = false; p.commentary2On = false; p.parentLog.add("5|x"); p.overtimeByDay[7L] = 90
        val q = Progress.fromJson(p.toJson())
        assertEquals(40, q.dailyLimitMinutes); assertEquals(2, q.extraLessonsToday); assertFalse(q.turnAnnounceOn); assertFalse(q.commentary2On)
        assertEquals(listOf("5|x"), q.parentLog.toList()); assertEquals(90, q.overtimeByDay[7L])
    }
    @Test fun oneBadValueDoesNotLoseTheRest() {
        val o = JSONObject(Progress().apply { totalStars = 77; pace = com.example.data.Pace.GENTLE }.toJson())
        o.put("secondsToday", "not a number"); o.put("lessonStars", "oops"); o.put("trophies", JSONObject().put("x", "bad"))
        val p = Progress.fromJson(o.toString())
        assertEquals(77, p.totalStars)
    }
    @Test fun garbageNeverCrashesAndIsKept() {
        val kv = MemoryKeyValue()
        val good = Progress().apply { totalStars = 55 }.toJson()
        kv.put(SaveStore.KEY, good)
        SaveStore.load(kv)                                        // a launch: makes the last-good copy
        kv.put(SaveStore.KEY, "{ this is not json")
        val p = SaveStore.load(kv)
        assertEquals("falls back to the last good copy", 55, p.totalStars)
        assertEquals("the unreadable text is kept, not thrown away", "{ this is not json", kv.get(SaveStore.UNREADABLE))
    }
    @Test fun totallyEmptyStartsFresh() {
        assertEquals(0, SaveStore.load(MemoryKeyValue()).totalStars)
    }
    @Test fun firstLaunchOfThisVersionKeepsOneSnapshot() {
        val kv = MemoryKeyValue(); val raw = Progress().apply { totalStars = 9 }.toJson(); kv.put(SaveStore.KEY, raw)
        SaveStore.load(kv)
        assertEquals(raw, kv.get(SaveStore.SNAP))
        kv.put(SaveStore.KEY, Progress().apply { totalStars = 10 }.toJson())
        SaveStore.load(kv)
        assertEquals("the snapshot is taken once", raw, kv.get(SaveStore.SNAP))
    }
    @Test fun settingsAndProgressSurviveARoundTrip() {
        val p = Progress(); p.soundOn = false; p.voiceOn = false; p.boardTheme = 2; p.ladderLevel = 4; p.totalStars = 120; p.clockDefault = true
        val q = Progress.fromJson(p.toJson())
        assertFalse(q.soundOn); assertFalse(q.voiceOn); assertEquals(2, q.boardTheme); assertEquals(4, q.ladderLevel); assertEquals(120, q.totalStars); assertTrue(q.clockDefault)
    }
}
