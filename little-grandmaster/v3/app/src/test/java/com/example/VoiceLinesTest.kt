package com.example

import com.example.audio.Phrases
import com.example.audio.VoiceKey
import com.example.engine.Motif
import com.example.ui.Dest
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Dumps every fixed sentence the app speaks to build/voice_lines.tsv (key, text) for tools/make_voice.py. */
class VoiceLinesTest {
    @Test fun dumpVoiceLines() {
        val c = TestContent.repo
        val lines = LinkedHashSet<String>()
        lines += Phrases.all()
        Dest.values().forEach { lines += it.spoken }
        for (l in c.lessons) for (s in l.steps) { lines += s.say; s.praise?.let { lines += it }; s.hint?.let { lines += it } }
        for (pg in c.matePages) lines += pg.say
        for (ch in c.challenges) lines += ch.say
        for (g in c.gmGames) { lines += g.intro; lines += g.outro; for (st in g.stops) { lines += st.say; lines += st.hint1; lines += st.hints } }
        val clean = lines.map { it.trim() }.filter { it.isNotBlank() && it.length < 600 }.distinct()
        assertTrue(clean.size > 300)
        // keys must be stable and collision-free
        val keys = clean.groupBy { VoiceKey.of(it) }
        assertTrue(keys.values.all { grp -> grp.map(VoiceKey::normalise).distinct().size == 1 })
        assertEquals(16, VoiceKey.of("Hello").length)
        assertEquals(VoiceKey.of("Great  job!"), VoiceKey.of(" great job! "))
        File("build").mkdirs()
        File("build/voice_lines.tsv").writeText(keys.entries.joinToString("\n") { (k, v) -> k + "\t" + v.first().replace("\t", " ").replace("\n", " ") } + "\n")
        assertTrue(Motif.values().all { m -> Phrases.coach(m, "rook", "queen").isNotBlank() })
    }
}
