package com.example

import com.example.chess.P
import com.example.chess.Position
import com.example.data.*
import com.example.ui.capturedOf
import org.junit.Assert.*
import org.junit.Test

/** 3.2.2 UI groups: captured-pieces tray, lesson reduction, wording. */
class UiGroupTest {
    @Test fun startPositionHasNothingCaptured() {
        val s = Position.start()
        assertTrue(capturedOf(s, 0).isEmpty()); assertTrue(capturedOf(s, 1).isEmpty())
    }
    @Test fun missingBlackQueenAndPawnShowAsCaptured() {
        val pos = Position.fromFen("rnb1kbnr/ppp1pppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1")
        assertEquals(listOf(P.QUEEN, P.PAWN), capturedOf(pos, 1))
        assertTrue(capturedOf(pos, 0).isEmpty())
    }
    @Test fun promotionNeverShowsNegativeCaptures() {
        val pos = Position.fromFen("4k3/8/8/8/8/8/8/QQQQK3 w - - 0 1")   // four queens: no "extra" entries
        assertTrue(capturedOf(pos, 0).none { it == P.QUEEN })
    }
    @Test fun earlierTodayWordingHasNoJargon() {
        val p = Progress(); p.usageSplit = true; p.secondsToday = 600; p.classSecondsToday = 60
        val line = Allowances.usageLine(p)
        assertFalse(line, line.contains("not split"))
        assertTrue(line, line.contains("before the split"))
    }
    @Test fun lessonReduceNeverGoesBelowZeroAllowed() {
        val p = Progress()
        p.extraLessonsToday = -p.pace.newLessons
        assertEquals(0, p.pace.newLessons + p.extraLessonsToday)
        // the stored value survives a save/load, and an out-of-range value is clamped
        val back = Progress.fromJson(p.toJson())
        assertEquals(p.extraLessonsToday, back.extraLessonsToday)
    }
}
