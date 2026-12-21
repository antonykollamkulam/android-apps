package com.example

import com.example.chess.Game
import com.example.chess.Move
import com.example.chess.Outcome
import com.example.chess.Position
import com.example.data.Allowances
import com.example.data.BackupRead
import com.example.data.Pace
import com.example.data.Progress
import com.example.ui.Endings
import com.example.ui.TwoPlayer
import com.example.data.Checkpoints
import com.example.data.PracticeSpots
import com.example.data.Recap
import com.example.data.SavedMatch
import com.example.ui.Commentary
import com.example.ui.detectiveAvailable
import com.example.ui.detectiveCases
import com.example.ui.parentFaq
import com.example.ui.unprotectedSquares
import org.junit.Assert.*
import org.junit.Test

class V311RulesTest {
    @Test fun malformedBackupIsRefusedAndLiveSaveStays() {
        val live = Progress()
        live.totalStars = 4242
        live.lessonStars["p1-board"] = 3
        val bad = Progress.readBackup("{")
        assertTrue(bad is BackupRead.Bad)
        assertEquals(4242, live.totalStars)
        assertEquals(3, live.lessonStars["p1-board"])
    }

    @Test fun missingShapeIsRefused() {
        assertTrue(Progress.readBackup("") is BackupRead.Bad)
        assertTrue(Progress.readBackup("hello") is BackupRead.Bad)
        assertTrue(Progress.readBackup("{}") is BackupRead.Bad)
    }

    @Test fun validBackupRoundTripsAndEmptyIsFlagged() {
        val p = Progress()
        p.totalStars = 1111
        p.lessonStars["p1-board"] = 1
        p.pace = Pace.GENTLE
        val read = Progress.readBackup(p.toJson())
        assertTrue(read is BackupRead.Ok)
        assertEquals(1111, (read as BackupRead.Ok).progress.totalStars)
        assertFalse(read.empty)
        val empty = Progress.readBackup(Progress().toJson())
        assertTrue((empty as BackupRead.Ok).empty)
    }

    @Test fun oldSaveLoadsWithoutQuotas() {
        val raw = """{"totalStars":42,"lessonStars":{"p1-board":3},"pace":"GENTLE","secondsToday":90}"""
        val p = Progress.fromJson(raw)
        assertEquals(42, p.totalStars)
        assertEquals(0, p.gamesPerDay)
        assertEquals(0, p.classQuotaMinutes)
        assertFalse(p.usageSplit)
        assertEquals(90, p.secondsToday)
    }

    @Test fun flagDrawsWhenOpponentCannotMate() {
        val queen = Position.fromFen("8/8/8/8/8/8/4Q3/4K2k w - - 0 1")
        val (w, _) = Endings.flag(queen, 0)
        assertEquals("bare king must not win", -1, w)
        val bareFlags = Position.fromFen("8/8/8/8/8/8/4Q3/4K2k w - - 0 1")
        val (w2, _) = Endings.flag(bareFlags, 1)
        assertEquals(0, w2)
        val minor = Position.fromFen("8/8/8/8/8/8/4N3/4K2k w - - 0 1")
        assertEquals(-1, Endings.flag(minor, 0).first)
        val bishopVsKnight = Position.fromFen("8/8/8/8/8/4n3/4B3/4K2k w - - 0 1")
        assertEquals(1, Endings.flag(bishopVsKnight, 0).first)
    }

    @Test fun pinnedEnPassantDoesNotSplitTheRepetitionKey() {
        val start = Position.fromFen("3k4/8/8/8/3p4/8/2P5/3RK3 w - - 0 1")
        val after = start.play(Move.parseUci("c2c4"))
        assertTrue(after.legalMoves().none { after.isEnPassant(it) })
        val parts = after.fen().split(" ").toMutableList()
        parts[3] = "-"
        val cleared = Position.fromFen(parts.joinToString(" "))
        assertEquals(cleared.repetitionKey(), after.repetitionKey())
    }

    @Test fun fiftyMoveCopyMentionsPawnMoves() {
        assertTrue(Endings.reason(com.example.chess.Outcome.FIFTY_MOVES).contains("pawn"))
        assertTrue(Endings.reason(com.example.chess.Outcome.STALEMATE).contains("no legal move"))
        assertFalse(Endings.reason(com.example.chess.Outcome.INSUFFICIENT).contains("Stalemate"))
    }

    @Test fun eachSupportedDrawHasItsOwnWordsAndIsNotCalledStalemate() {
        val stale = Endings.reason(com.example.chess.Outcome.STALEMATE)
        val dead = Endings.reason(com.example.chess.Outcome.INSUFFICIENT)
        val fifty = Endings.reason(com.example.chess.Outcome.FIFTY_MOVES)
        val reps = Endings.reason(com.example.chess.Outcome.REPETITION)
        val agreed = Endings.agreed
        val bare = Position.fromFen("8/8/8/8/8/4k3/8/4K3 w - - 0 1")
        val flagDraw = Endings.flag(bare, 0).second
        val flagWin = Endings.flag(Position.fromFen("q7/8/8/8/8/4k3/8/4K3 w - - 0 1"), 0).second
        assertTrue(stale.contains("no legal move") && stale.contains("not in check"))
        assertFalse(stale.contains("safe square"))
        assertFalse(dead.contains("Stalemate") || dead.contains("no legal move"))
        assertTrue(dead.contains("cannot checkmate"))
        assertTrue(fifty.contains("pawn") && fifty.contains("capture") && fifty.contains("50"))
        assertTrue(fifty.contains("does not use a 75-move rule"))
        assertTrue(reps.contains("three"))
        assertTrue(reps.contains("does not wait for five"))
        assertTrue(agreed.contains("agreed"))
        assertTrue(flagDraw.contains("draw") && !flagDraw.contains("Stalemate"))
        assertTrue(flagWin.contains("win") && !flagWin.contains("Stalemate"))
        val all = listOf(stale, dead, fifty, reps, agreed, flagDraw, flagWin)
        assertEquals(all.size, all.toSet().size)
        val two = TwoPlayer.ended(Game("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1"))!!
        assertEquals(Outcome.STALEMATE, Game("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1").outcome())
        assertEquals(stale, two.explain)
        assertEquals(stale, TwoPlayer.phrase(two))
        val deadGame = TwoPlayer.ended(Game("8/8/8/8/8/4k3/8/4K3 w - - 0 1"))!!
        assertEquals(Outcome.INSUFFICIENT, Game("8/8/8/8/8/4k3/8/4K3 w - - 0 1").outcome())
        assertEquals(dead, deadGame.explain)
        assertFalse(deadGame.why.contains("Stalemate"))
        val fiftyGame = Game("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 100 50")
        assertEquals(Outcome.FIFTY_MOVES, fiftyGame.outcome())
        assertEquals(fifty, TwoPlayer.ended(fiftyGame)!!.explain)
        assertEquals(fifty, TwoPlayer.phrase(TwoPlayer.ended(fiftyGame)!!))
        val repeated = Game()
        for (u in listOf("g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8")) assertTrue(repeated.playUci(u))
        assertEquals(Outcome.REPETITION, repeated.outcome())
        assertEquals(reps, TwoPlayer.phrase(TwoPlayer.ended(repeated)!!))
        val quiet = Position.fromFen("4k3/8/8/8/8/8/4P3/4K3 w - - 40 1")
        assertEquals(0, quiet.play(Move.parseUci("e2e4")).halfmove)
        val hit = Position.fromFen("4k3/8/8/8/8/3p4/4P3/4K3 w - - 40 1")
        assertEquals(0, hit.play(Move.parseUci("e2d3")).halfmove)
        val stepped = Position.fromFen("4k3/8/8/8/8/8/8/4K3 w - - 40 1")
        assertEquals(41, stepped.play(Move.parseUci("e1d1")).halfmove)
        val queenVsKing = Position.fromFen("8/8/8/8/8/4k3/8/4K2Q w - - 0 1")
        assertFalse(queenVsKing.insufficientMaterial())
        assertEquals(-1, Endings.flag(queenVsKing, 0).first)
        assertEquals(flagDraw, Endings.flag(queenVsKing, 0).second)
        assertEquals(0, Endings.flag(queenVsKing, 1).first)
        val faq = parentFaq().joinToString("\n") { it.first + " " + it.second }
        assertTrue(faq.contains("75"))
        assertTrue(faq.contains("not a stalemate"))
    }

    @Test fun oneGameGrantIsConsumedOnceAndQuotasStayOff() {
        val p = Progress()
        p.pace = Pace.GENTLE
        p.secondsToday = p.dailyLimitSeconds
        assertFalse(Allowances.canStartNewMatch(p))
        assertNull(Allowances.gamesCap(p))
        Allowances.armGrant(p)
        assertTrue(Allowances.canStartNewMatch(p))
        Allowances.noteFirstMove(p, "ai")
        assertEquals("consumed", p.oneExtraGame)
        Allowances.noteFirstMove(p, "ai")
        assertEquals("consumed", p.oneExtraGame)
        assertEquals("ai", p.oneExtraMatchId)
    }

    @Test fun repairedDiagramsHaveNoBackRankPawn() {
        val repo = TestContent.repo
        val ids = listOf("p1-rook2", "p1-bishop2", "p1-queen", "p1-knight2")
        for (id in ids) {
            val lesson = repo.lesson(id)!!
            for (step in lesson.steps) {
                val fen = step.fen ?: continue
                if (step.type == "talk" || step.type == "stars") {
                    Position.fromFen(fen, false)
                }
            }
        }
        assertThrows(IllegalArgumentException::class.java) { Position.fromFen("8/8/8/8/8/8/8/P6K w - - 0 1") }
    }

    @Test fun faqUsesTheStandingMinutesAndDoesNotClaimFifteen() {
        val text = parentFaq().joinToString("\n") { it.first + "\n" + it.second }
        assertTrue(text.contains(Pace.GENTLE.minutes.toString()))
        assertTrue(text.contains(Pace.INTENSIVE.minutes.toString()))
        assertFalse(text.contains("15–20"))
        assertFalse(text.contains("15-20"))
        assertTrue(text.contains("Allow one game"))
        assertTrue(text.contains("broken file") || text.contains("refuses"))
        assertTrue(text.contains("Watch and learn"))
        assertTrue(text.contains("does not interrupt"))
        assertTrue(text.contains("Resume saved game"))
    }

    @Test fun detectiveMarksOnlyUndefendedPieces() {
        for (c in detectiveCases) {
            val pos = c.position()
            val answers = c.answers()
            assertTrue(c.id, answers.isNotEmpty())
            assertEquals(answers, unprotectedSquares(pos, pos.turn))
            for (s in answers) {
                val pc = pos.at(s)
                assertTrue(pos.isAttacked(s, 1 - com.example.chess.P.color(pc)))
                assertFalse(pos.isAttacked(s, com.example.chess.P.color(pc)))
            }
        }
    }

    @Test fun checkpointReplaysMovesClocksAndDoesNotSpendTheGrantAgain() {
        val start = Position.START
        val g = Game(start)
        assertTrue(g.playUci("e2e4"))
        assertTrue(g.playUci("e7e5"))
        val saved = SavedMatch("m1", "ai", start, g.moves.map { it.uci() }, 0, 240_000, 300_000, 300, 3, true, false, 2, false)
        val again = Checkpoints.parse(saved.toJson())!!
        assertEquals(saved, again)
        val replay = again.replay()
        assertEquals(2, replay.ply)
        assertEquals(g.position.fen(), replay.position.fen())
        assertEquals(0, replay.position.turn)
        val p = Progress()
        Allowances.armGrant(p)
        Allowances.noteFirstMove(p, "m1")
        assertEquals("consumed", p.oneExtraGame)
        Allowances.noteFirstMove(p, "m1")
        assertEquals("consumed", p.oneExtraGame)
        assertEquals("m1", p.oneExtraMatchId)
        Checkpoints.put(p, again)
        assertTrue(Allowances.canEnter(p, "m1"))
        p.secondsToday = p.dailyLimitSeconds
        assertTrue(Allowances.canEnter(p, "m1"))
        assertFalse(Allowances.canStartNewMatch(p))
    }

    @Test fun practiceSpotIsALegalMoveAndRecapNamesTheRules() {
        val packed = PracticeSpots.pack(Position.START, "e2e4")
        assertEquals(Position.START to "e2e4", PracticeSpots.legal(packed))
        assertNull(PracticeSpots.legal(Position.START))
        assertNull(PracticeSpots.legal("$Position.START|e2e5"))
        val stale = Game("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1")
        val text = Recap.text(stale, "Stalemate.")
        assertTrue(text.lowercase().contains("no legal move"))
        assertTrue(text.contains("0 moves"))
    }

    @Test fun detectiveStaysBehindTheLessonAndCommentaryDoesNotNameABestMove() {
        assertTrue(detectiveAvailable(mapOf("p1-knight1" to 1)).any { it.id == "det-knight" })
        val two = detectiveCases.first { it.id == "det-two" }
        assertEquals(2, two.answers().size)
        assertTrue(detectiveAvailable(emptyMap()).isEmpty())
        val pos = Position.fromFen(Position.START)
        val mv = pos.legalMoves().first()
        val line = Commentary.onMove(pos, mv, 1)
        val blob = line.caption.lowercase()
        assertFalse(blob.contains("best"))
        assertFalse(blob.contains("stockfish"))
        assertFalse(blob.contains("elo"))
    }

    @Test fun mateInOneLeavesEarlierMovesToTry() {
        val g = Game("k7/2K5/8/8/8/8/8/1R6 w - - 0 1")
        assertTrue(g.playUci("b1a1"))
        assertEquals(g.outcome().name + " " + g.position.legalMoves().map { it.uci() }, com.example.chess.Outcome.CHECKMATE, g.outcome())
        assertTrue(g.positionAt(0).legalMoves().size > 1)
    }

    @Test fun scrapbookDateUsesTheStoredDayAndAdultComputerHasNoElo() {
        assertEquals("6 Nov 2026", com.example.data.Scrapbook.dayLabel("20763"))
        assertEquals("No date stored", com.example.data.Scrapbook.dayLabel("legacy"))
        val adult = com.example.engine.Ladder.adult
        assertEquals("Adult computer", adult.name)
        assertEquals(20, adult.skill)
        assertEquals(null, adult.elo)
        assertEquals(0.0, adult.randomRate, 0.0)
        assertTrue(adult.useStockfish)
    }

    @Test fun grantDoesNotChangeTheDailyPace() {
        val p = Progress()
        val before = p.pace
        p.extraMinutesToday += 10
        Allowances.armGrant(p)
        assertEquals(before, p.pace)
        assertEquals(10, p.extraMinutesToday)
        assertEquals(0, p.gamesPerDay)
    }
}
