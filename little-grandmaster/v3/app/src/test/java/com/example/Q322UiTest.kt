package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.chess.Position
import com.example.chess.Move
import com.example.data.*
import com.example.engine.EngineService
import com.example.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** QA 3.2.2 round: UI behaviour fixes (Q-10 gate, Q-11/12/21 words). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h914dp-port-420dpi", sdk = [35], application = android.app.Application::class)
class Q322UiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun mkState(timeUp: Boolean): AppState {
        val kv = MemoryKeyValue()
        val p = Progress(); p.rollDay(Course.epochDay()); p.dailyLimitMinutes = 25
        p.lessonStars["p1-knight1"] = 3; p.lessonStars["p1-rook1"] = 3
        if (timeUp) p.secondsToday = p.dailyLimitSeconds + 5
        kv.put("progress", p.toJson()); kv.put(Tour.SEEN_KEY, "1"); kv.put(AppState.KID_TOUR_KEY, "1")
        return AppState(ApplicationProvider.getApplicationContext(), TestContent.repo, kv, EngineService(null), null, null)
    }
    private fun show(content: @Composable () -> Unit) { rule.setContent { CompositionLocalProvider(LocalReduceMotion provides true) { KidTheme { content() } } }; rule.waitForIdle() }

    @Test fun q10_detectiveNextWaitsBehindTheTimeUpCard() {
        val s = mkState(timeUp = true)
        assertTrue("two cases open", detectiveOpen(s).size >= 2)
        show { DetectivePlay(s) {} }
        rule.onNodeWithText("Next").performClick(); rule.waitForIdle()
        assertNotNull("the time-up card is asked for", s.startRequest)
        // the same gate lets the child on after a grown-up adds time: the pending 'go' moves to the next case
        s.startRequest = null
    }
    @Test fun q10_detectiveNextWorksWhenThereIsTime() {
        val s = mkState(timeUp = false)
        show { DetectivePlay(s) {} }
        rule.onNodeWithText("Next").performClick(); rule.waitForIdle()
        assertNull(s.startRequest)
    }
    @Test fun q10_blockedPathsAreAllGated() {
        // every button that starts a new round goes through tryStart (source check keeps a future "Next" from leaking)
        val dir = java.io.File("src/main/java/com/example/ui")
        fun src(n: String) = java.io.File(dir, n).readText()
        assertTrue(src("Detective.kt").contains("""SoftButton("Next", icon = KidIcons.arrowForward) { state.tryStart("""))
        assertTrue(src("Challenges.kt").contains("""BigButton("Try again", emoji = "🔁", color = Kid.orange) { state.tryStart("""))
        assertTrue(src("LessonPlayer.kt").contains("""BigButton("Try again", emoji = "▶", color = Kid.primary) { state.tryStart("""))
    }
    @Test fun q11_timeUpCardNamesTheRightNavigation() {
        for ((mode, word) in listOf(NavMode.BAR to "at the bottom", NavMode.RAIL to "on the left")) {
            val s = mkState(timeUp = true)
            s.startRequest = StartRequest(TimeGate.Kind.LESSON, TimeGate.blockFor(s.progress, TimeGate.Kind.LESSON)!!) {}
            rule.activityRule.scenario.onActivity { }
            show { CompositionLocalProvider(LocalNavShown provides mode) { Box(Modifier.fillMaxSize()) { TimeUpHost(s) } } }
            rule.onNodeWithText("The buttons $word still work", substring = true).assertExists()
            return   // one setContent per test: BAR is checked here, RAIL in the next test
        }
    }
    @Test fun q11_timeUpCardOnRail() {
        val s = mkState(timeUp = true)
        s.startRequest = StartRequest(TimeGate.Kind.LESSON, TimeGate.blockFor(s.progress, TimeGate.Kind.LESSON)!!) {}
        show { CompositionLocalProvider(LocalNavShown provides NavMode.RAIL) { Box(Modifier.fillMaxSize()) { TimeUpHost(s) } } }
        rule.onNodeWithText("The buttons on the left still work", substring = true).assertExists()
        rule.onAllNodesWithText("tabs", substring = true).assertCountEquals(0)
    }
    @Test fun q12_dailyPuzzleHeaderCountsLikeTheCard() {
        val s = mkState(timeUp = false)
        val t = PuzzleTask("t1", "6k1/5ppp/8/8/8/8/5PPP/4R1K1 w - - 0 1", listOf("e1e8"), false, true, "mate")
        show { PuzzlePlayer(s, listOf(t, t), "Daily Puzzles", numberFrom = 1, numberOf = 3) {} }
        rule.onNodeWithText("Daily Puzzles  2/3", substring = true).assertExists()
    }

    @Test fun q04_rotationKeepsTheGameOnScreen() {
        val s = mkState(timeUp = false)
        s.progress.openMatch = """{"id":"g1","kind":"ai","fen":"${Position.START}","uci":"e2e4 e7e5 g1f3 b8c6","kid":0,"rung":1,"wms":280000,"bms":290000,"base":300,"inc":3,"hints":3}"""
        val t = androidx.compose.ui.test.junit4.StateRestorationTester(rule)
        t.setContent { CompositionLocalProvider(LocalReduceMotion provides true) { KidTheme { MatchScreen(s) } } }
        rule.onNodeWithText("Continue your game", substring = true).performClick(); rule.waitForIdle()
        rule.onNodeWithText("Resign", substring = true).assertExists()
        t.emulateSavedInstanceStateRestore()   // what rotating the phone does
        rule.waitForIdle()
        rule.onNodeWithText("Resign", substring = true).assertExists()
        rule.onAllNodesWithText("Continue your game", substring = true).assertCountEquals(0)
    }

    @Test fun owner_myBoardOpensFromTheSlimStripOnPhone() {
        val s = mkState(timeUp = false)
        show { LearnScreen(s, onOpen = { _, _ -> }) }
        rule.onNodeWithTag("myBoardStrip").assertExists()
        rule.onAllNodesWithTag("myBoard").assertCountEquals(0)
        rule.onNodeWithTag("myBoardStrip").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("myBoard").assertExists()
        rule.onNodeWithText("Hide my board").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("myBoardStrip").assertExists()
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi", sdk = [35], application = android.app.Application::class) fun owner_myBoardFillsTabletLearn() {
        val s = mkState(timeUp = false)
        show { LearnScreen(s, onOpen = { _, _ -> }) }
        val b = rule.onNodeWithTag("myBoard").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("board card is on the right and tall: $b", b.left > root.width * 0.55f && b.height > root.height * 0.45f)
        for (t in listOf("More lessons", "Up next")) {   // the pager and the legend sit inside the screen, not under its bottom edge (found live on the tablet proxy)
            val n = rule.onNodeWithText(t).fetchSemanticsNode()
            val bottom = n.positionInRoot.y + n.size.height
            assertTrue("$t fully on screen: bottom=$bottom of ${root.height}", bottom <= root.height + 1f)
        }
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi", sdk = [35], application = android.app.Application::class) fun tabletPanelShowsMoveStoryAndTip() {
        val s = mkState(timeUp = false)
        s.progress.openMatch = """{"id":"g1","kind":"ai","fen":"${Position.START}","uci":"e2e4 e7e5 g1f3 b8c6","kid":0,"rung":1,"wms":280000,"bms":290000,"base":300,"inc":3,"hints":3}"""
        show { MatchScreen(s) }
        rule.onNodeWithText("Continue your game", substring = true).performClick(); rule.waitForIdle()
        rule.onNodeWithTag("moveStory").assertExists()
        rule.onNodeWithTag("coachTip").assertExists()
    }

    @Test fun q04_rotationInTheRealShellKeepsTheGame() {
        val s = mkState(timeUp = false)
        s.progress.openMatch = """{"id":"g1","kind":"ai","fen":"${Position.START}","uci":"e2e4 e7e5 g1f3 b8c6","kid":0,"rung":1,"wms":280000,"bms":290000,"base":300,"inc":3,"hints":3}"""
        var land by mutableStateOf(false)
        rule.setContent { CompositionLocalProvider(LocalReduceMotion provides true) { KidTheme {
            Box(Modifier.then(if (land) Modifier.size(914.dp, 411.dp) else Modifier.size(411.dp, 914.dp))) { ChessSparksApp(s, initial = Dest.MATCH, tickEnabled = false) }
        } } }
        rule.waitForIdle()
        rule.onNodeWithText("Continue your game", substring = true).performClick(); rule.waitForIdle()
        rule.onNodeWithText("Resign", substring = true).assertExists()
        land = true; rule.waitForIdle()   // the bottom bar becomes the side rail
        rule.onNodeWithText("Resign", substring = true).assertExists()
        rule.onAllNodesWithText("Continue your game", substring = true).assertCountEquals(0)
        land = false; rule.waitForIdle()
        rule.onNodeWithText("Resign", substring = true).assertExists()
    }

    @Test @Config(qualifiers = "w1280dp-h700dp-land-xhdpi", sdk = [35], application = android.app.Application::class) fun tabletSetupShowsPlayWithoutScrolling() {
        val s = mkState(timeUp = false)
        show { MatchScreen(s) }
        val n = rule.onNodeWithTag("playBtn").fetchSemanticsNode()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val bottom = n.positionInRoot.y + n.size.height
        assertTrue("Play! is on screen without scrolling: bottom=$bottom of ${root.height}", bottom <= root.height + 1f && n.positionInRoot.y >= 0f)
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi", sdk = [35], application = android.app.Application::class) fun tabletPanelMoveStoryGrowsAsMovesAreMade() {
        val s = mkState(timeUp = false)
        show { MatchScreen(s) }
        rule.onNodeWithText("White").performClick()
        rule.onNodeWithTag("playBtn").performClick(); rule.waitForIdle()
        rule.onAllNodesWithTag("moveStory").assertCountEquals(0)
        fun tapSquare(file: Int, rank: Int) = rule.onNodeWithTag("designBoard").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * (file + 0.5f) / 8f, height * (7 - rank + 0.5f) / 8f)) }
        tapSquare(4, 1); rule.waitForIdle(); tapSquare(4, 3); rule.waitForIdle()
        rule.onNodeWithTag("moveStory").assertExists()
        rule.onNodeWithText("e2", substring = true).assertExists()
    }

    private companion object { const val tabL = "w1280dp-h800dp-land-xhdpi"; const val tabP = "w800dp-h1280dp-port-xhdpi" }
    @Test @Config(qualifiers = tabL, sdk = [35], application = android.app.Application::class) fun ownerReview_tabletHomeDailyTilesBigAndMascotInsideHero() {
        val s = mkState(timeUp = false)
        show { HomeScreen(s, {}, {}, {}, {}, {}) }
        val tiles = rule.onAllNodesWithTag("dailyTile").fetchSemanticsNodes()
        assertEquals(3, tiles.size)
        assertTrue("daily tiles are big (px): ${tiles.map { it.size.height }}", tiles.all { it.size.height >= 200 })
        val hero = rule.onNodeWithTag("heroCard").fetchSemanticsNode().boundsInRoot
        val m = rule.onNodeWithTag("heroMascot").fetchSemanticsNode().boundsInRoot
        assertTrue("mascot $m fully inside hero $hero with a margin", m.left >= hero.left + 16 && m.top >= hero.top + 16 && m.right <= hero.right - 16 && m.bottom <= hero.bottom - 16)
        for (d in listOf("Just the lesson", "Stars")) {
            val k = rule.onNodeWithContentDescription(d).fetchSemanticsNode().boundsInRoot
            assertFalse("mascot $m crowds $d $k", k.overlaps(m))
        }
    }
    @Test @Config(qualifiers = tabL, sdk = [35], application = android.app.Application::class) fun ownerReview_tabletLearnStonesBigAndMoreCue() {
        val s = mkState(timeUp = false)
        show { LearnScreen(s, onOpen = { _, _ -> }) }
        val stone = rule.onNodeWithContentDescription("start here", substring = true).fetchSemanticsNode()
        assertTrue("current stone is large (px): ${stone.size}", stone.size.height >= 300)
        rule.onNodeWithTag("moreUnitsCue").assertExists()   // the next unit is not just cut off
    }
    @Test fun n04_phoneLearnShowsTheNextLessonStoneWithoutScrolling() {
        val s = mkState(timeUp = false)
        show { LearnScreen(s, onOpen = { _, _ -> }) }
        rule.onNodeWithTag("myBoardStrip").assertIsDisplayed()
        rule.onNodeWithContentDescription("start here", substring = true).assertIsDisplayed()
        val strip = rule.onNodeWithTag("myBoardStrip").fetchSemanticsNode()
        assertTrue("the strip is slim (px): ${strip.size.height}", strip.size.height < 420)
    }
    @Test @Config(qualifiers = tabL, sdk = [35], application = android.app.Application::class) fun ownerReview_tabletLastMovesUseTheFreeHeight() {
        val s = mkState(timeUp = false)
        val mv = "e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8c5 c2c3 d7d6 e1g1 e8g8"
        s.progress.openMatch = """{"id":"g1","kind":"ai","fen":"${Position.START}","uci":"$mv","kid":0,"rung":1,"wms":280000,"bms":290000,"base":300,"inc":3,"hints":3}"""
        show { MatchScreen(s) }
        rule.onNodeWithText("Continue your game", substring = true).performClick(); rule.waitForIdle()
        val rows = rule.onAllNodesWithText("→", substring = true).fetchSemanticsNodes().size
        assertTrue("several of the last moves are listed on a tablet: $rows", rows >= 3)
        val card = rule.onNodeWithTag("moveStory").fetchSemanticsNode()
        val pin = rule.onNodeWithText("Resign", substring = true).fetchSemanticsNode()
        assertTrue("move list ends above the buttons", card.positionInRoot.y + card.size.height <= pin.positionInRoot.y + 1f)
    }

    @Test fun n10_startupParsesNoBigFileOnTheMainThread() {
        val main = Thread.currentThread()
        val reads = java.util.Collections.synchronizedList(mutableListOf<Pair<String, Thread>>())
        val repo = ContentRepo { path -> reads += path to Thread.currentThread(); TestContent.read(path) }
        repo.deferHeavy = true
        val kv = MemoryKeyValue()
        val p = Progress(); p.rollDay(Course.epochDay())
        kv.put("progress", p.toJson()); kv.put(Tour.SEEN_KEY, "1"); kv.put(AppState.KID_TOUR_KEY, "1")
        val s = AppState(ApplicationProvider.getApplicationContext(), repo, kv, EngineService(null), null, null)
        val heavy = listOf("content/puzzles.json", "content/mates.json", "content/challenges.json", "gm/library.json", "gm/library.pgn")
        assertTrue("starting the app reads no big file: ${reads.map { it.first }}", reads.none { it.first in heavy })
        val latch = java.util.concurrent.CountDownLatch(1)
        repo.preloadAll { latch.countDown() }
        assertTrue("preload finishes", latch.await(60, java.util.concurrent.TimeUnit.SECONDS))
        val heavyReads = reads.filter { it.first in heavy }
        assertTrue("every big file is read: ${heavyReads.map { it.first }}", heavyReads.map { it.first }.toSet().containsAll(heavy))
        assertTrue("and never on the main thread", heavyReads.none { it.second == main })
        s.ensureToday()
        assertEquals("today's puzzles are chosen once the preload is done", 3, s.progress.dailyIds.size)
    }

    /** Solves a two-ply puzzle (opponent move, then the child's one move) by tapping the board. */
    private fun solveTwoPly(t: com.example.ui.PuzzleTask) {
        val pos = Position.fromFen(t.fen)
        val kidColor = 1 - pos.turn
        val mv = t.moves[1]
        val f = mv[0] - 'a'; val r = mv[1] - '1'; val f2 = mv[2] - 'a'; val r2 = mv[3] - '1'
        fun tap(file: Int, rank: Int) = rule.onNodeWithTag("designBoard").performTouchInput {
            val x = if (kidColor == 1) 7 - file else file; val y = if (kidColor == 1) rank else 7 - rank
            click(androidx.compose.ui.geometry.Offset(width * (x + 0.5f) / 8f, height * (y + 0.5f) / 8f))
        }
        rule.mainClock.advanceTimeBy(3000); rule.waitForIdle()
        tap(f, r); rule.waitForIdle(); tap(f2, r2); rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
    }

    @Test fun n03_nextPuzzleAfterTimeUpWaitsBehindTheTimeUpCard() {
        val s = mkState(timeUp = true)
        val two = TestContent.repo.puzzles.filter { it.moves.size == 2 }.take(2).map { com.example.ui.PuzzleBook.task(it) }
        assertEquals(2, two.size)
        show { PuzzlePlayer(s, two, "Daily Puzzles") {} }
        solveTwoPly(two[0])
        rule.onNodeWithText("Next puzzle").performClick(); rule.waitForIdle()
        assertNotNull("time is up: the next puzzle is held back behind the explained card", s.startRequest)
        rule.onNodeWithText("Daily Puzzles  1/2", substring = true).assertExists()   // still on the finished puzzle
        s.startRequest!!.go(); rule.waitForIdle()                                      // a grown-up added time
        rule.onNodeWithText("Daily Puzzles  2/2", substring = true).assertExists()
    }
    @Test fun n03_nextPuzzleWithTimeLeftJustGoesOn() {
        val s = mkState(timeUp = false)
        val two = TestContent.repo.puzzles.filter { it.moves.size == 2 }.take(2).map { com.example.ui.PuzzleBook.task(it) }
        show { PuzzlePlayer(s, two, "Daily Puzzles") {} }
        solveTwoPly(two[0])
        rule.onNodeWithText("Next puzzle").performClick(); rule.waitForIdle()
        assertNull(s.startRequest)
        rule.onNodeWithText("Daily Puzzles  2/2", substring = true).assertExists()
    }

    /**
     * The other "again / next" paths of the time-up rule (owner: new rounds wait, the current one finishes). Gated ones are pinned here by their source line;
     * the ones that stay open are the SAME round, documented so a later edit does not gate them by accident.
     */
    @Test fun n03_everyAgainPathIsEitherGatedOrDocumented() {
        fun src(f: String) = java.io.File("src/main/java/com/example/ui/$f").readText()
        val pairs = listOf("Challenges.kt" to "BigButton(\"Try again\"", "LessonPlayer.kt" to "BigButton(\"Try again\"", "Detective.kt" to "tryStart(", "Puzzles.kt" to "if (i + 1 < tasks.size) state.tryStart(")
        for ((f, key) in pairs) {
            val lines = src(f).lines().filter { it.contains(key) }
            assertTrue("$f has $key", lines.isNotEmpty())
            assertTrue("$f: every '$key' goes through tryStart: $lines", lines.all { it.contains("tryStart(") })
        }
        // same round, deliberately not gated: Masters "Keep going" (resumes the SAME master game after a pause), lesson / brain-game "Start again" (restarts the step in hand)
        assertTrue(src("Grandmaster.kt").contains("SoftButton(\"Keep going\""))
        assertTrue(src("LessonPlayer.kt").contains("SoftButton(\"Start again\""))
    }

    @Test fun n01_boardStaysBigAtFont2OnPhonePortrait() {
        val s = mkState(timeUp = false)
        s.progress.openMatch = """{"id":"g1","kind":"ai","fen":"${Position.START}","uci":"e2e4 e7e5 g1f3 b8c6","kid":0,"rung":1,"wms":280000,"bms":290000,"base":300,"inc":3,"hints":3}"""
        rule.setContent { val d = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, 2f), LocalReduceMotion provides true) { KidTheme { MatchScreen(s) } } }
        rule.waitForIdle()
        rule.onNodeWithText("Continue your game", substring = true).performClick(); rule.waitForIdle()
        val b = rule.onNodeWithTag("designBoard").fetchSemanticsNode()
        val root = rule.onRoot().fetchSemanticsNode()
        assertTrue("board is at least 70% of the width at font 2.0: ${b.size.width} of ${root.size.width}", b.size.width >= root.size.width * 0.7f)
        val resign = rule.onNodeWithText("Resign", substring = true).fetchSemanticsNode()
        assertTrue("and Resign is whole and inside: y=${resign.positionInRoot.y} h=${resign.size.height} of ${root.size.height}", resign.size.height > 0 && resign.positionInRoot.y + resign.size.height <= root.size.height + 1f)
    }

    private fun showAt(fs: Float, content: @Composable () -> Unit) { rule.setContent { val d = androidx.compose.ui.platform.LocalDensity.current
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, fs), LocalReduceMotion provides true) { KidTheme { content() } } }; rule.waitForIdle() }
    @Test @Config(qualifiers = tabP, sdk = [35], application = android.app.Application::class) fun n07_tabletPortraitMascotDoesNotCoverAnyStep() {
        val s = mkState(timeUp = false)
        show { HomeScreen(s, {}, {}, {}, {}, {}) }
        val ms = rule.onAllNodesWithTag("heroMascot").fetchSemanticsNodes()
        if (ms.isNotEmpty()) {
            val m = ms[0].boundsInRoot
            for (d in listOf("Warm-up", "Lesson", "Puzzles", "Game", "Stars", "Just the lesson")) {
                val k = rule.onNodeWithContentDescription(d).fetchSemanticsNode().boundsInRoot
                assertFalse("mascot $m covers $d $k", k.overlaps(m))
            }
            rule.onNodeWithText("Stars").fetchSemanticsNode().boundsInRoot.let { assertFalse("mascot $m covers the Stars word $it", it.overlaps(m)) }
        }
    }
    @Test @Config(qualifiers = tabP, sdk = [35], application = android.app.Application::class) fun n08_tabletPortraitFont2DailyTilesStayBig() {
        val s = mkState(timeUp = false)
        showAt(2f) { HomeScreen(s, {}, {}, {}, {}, {}) }
        val tiles = rule.onAllNodesWithTag("dailyTile").fetchSemanticsNodes()
        assertEquals(3, tiles.size)
        assertTrue("daily tiles are real tiles at 2.0 on tablet portrait (px): ${tiles.map { it.size }}", tiles.all { it.size.height >= 150 && it.size.height >= it.size.width / 3 })
        val root = rule.onRoot().fetchSemanticsNode().size
        for (t in tiles) assertTrue("tile whole inside the screen", t.positionInRoot.y >= 0f && t.positionInRoot.y + t.size.height <= root.height)
    }

    @Test @Config(qualifiers = "w1280dp-h700dp-land-xhdpi", sdk = [35], application = android.app.Application::class) fun n06_tabletTwoPlayerSetupWithClockShowsPlayWithoutScrolling() {
        val s = mkState(timeUp = false)
        show { MatchScreen(s) }
        rule.onNodeWithText("vs a person").performClick(); rule.waitForIdle()
        rule.onNodeWithText("With a clock").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Each side gets the same time", substring = true).assertExists()
        val n = rule.onNodeWithTag("playBtn2").fetchSemanticsNode()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val bottom = n.positionInRoot.y + n.size.height
        assertTrue("2P Play! is on screen without scrolling even with the clock options: bottom=$bottom of ${root.height}", bottom <= root.height + 1f && n.positionInRoot.y >= 0f)
    }
    @Test fun n09_aClockChosenForTwoPlayerDoesNotCarryToVsComputer() {
        val s = mkState(timeUp = false)
        show { MatchScreen(s) }
        rule.onNodeWithText("vs a person").performClick(); rule.waitForIdle()
        rule.onNodeWithText("With a clock").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Each side gets the same time", substring = true).assertExists()
        rule.onNodeWithText("vs Computer").performClick(); rule.waitForIdle()
        rule.onAllNodesWithText("Each side gets the same time", substring = true).assertCountEquals(0)   // the Computer setup is still "No clock"
        rule.onNodeWithText("vs a person").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Each side gets the same time", substring = true).assertExists()   // and the 2P choice is still there
        rule.onNodeWithTag("playBtn2").performClick(); rule.waitForIdle()
        assertTrue("2P clock saved on its own field", s.progress.twoClockOn)
        assertFalse("and the Computer default is untouched", s.progress.clockDefault)
    }

    @Test fun n02_addTimeSheetShowsAMoreBelowCueAndTheCueScrollsToEveryDay() {
        val s = mkState(timeUp = true)
        val req = StartRequest(TimeGate.Kind.GAME, TimeGate.blockFor(s.progress, TimeGate.Kind.GAME, false)!!, {})
        showAt(2f) { Box(Modifier.fillMaxSize()) { AddTimeSheet(s, req) {} } }
        rule.onNodeWithTag("moreBelowCue").assertExists()
        rule.onNodeWithTag("moreBelowCue").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("daily5").assertIsDisplayed()
        rule.onAllNodesWithTag("moreBelowCue").assertCountEquals(0)   // at the end there is nothing more below
        rule.onNodeWithTag("addTimeClose").assertIsDisplayed()
    }
    @Test fun q22_grownUpsPageSummaryIsPlainLines() {
        val s = mkState(timeUp = false)
        show { ParentsScreen(s, startUnlocked = true) }
        val t = rule.onNodeWithTag("timeSummary").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }
        assertTrue(t, t.contains("Daily limit:") && t.contains("Today's limit:") && t.contains("Used today:") && t.contains("Left today:"))
        assertFalse(t, t.contains("→") || t.contains("·"))
    }

    @Test fun n13_puzzlesTabChipsAllFitTheStripOnAPhone() {
        val s = mkState(timeUp = false)
        show { PuzzlesScreen(s) }
        val root = rule.onRoot().fetchSemanticsNode().size
        val d = rule.density.density
        for (t in listOf("Today", "Collection", "Brain games")) {
            val n = rule.onAllNodesWithText(t)[0].fetchSemanticsNode()
            assertTrue("$t chip whole with a margin on the right: right=${n.boundsInRoot.right} of ${root.width}", n.boundsInRoot.right <= root.width - 16 * d)
        }
        rule.onAllNodesWithTag("segmentedMore").assertCountEquals(0)   // nothing is cut off, so no fade
    }

    @Test fun q17_twoPlayerResultSaysEachThingOnce() {
        val r = TwoPlayer.resigned(1)
        assertEquals("Shake hands. Well played!", TwoPlayer.screenExplain(r))
        assertFalse(TwoPlayer.screenExplain(r)!!.contains("gives up"))
        assertEquals(com.example.audio.Phrases.blackResigned, TwoPlayer.phrase(r))   // the spoken line keeps the full sentence
        val mate = TwoPlayerEnd(0, "Checkmate", "Checkmate. The king is attacked and there is no legal reply.")
        assertEquals("The king is attacked and there is no legal reply.", TwoPlayer.screenExplain(mate))
        assertNull(TwoPlayer.screenExplain(TwoPlayerEnd(0, "Time ran out", "Time ran out")))
    }
    @Test fun n11_roundThingsPassTheirShapeSoTheFocusHighlightIsNotASquare() {
        val dir = java.io.File("src/main/java/com/example/ui")
        val common = java.io.File(dir, "Common.kt").readText()
        assertTrue(common.contains("fun Modifier.pressable(enabled: Boolean = true, shape: androidx.compose.ui.graphics.Shape? = null"))
        assertTrue(common.contains("if (shape != null) it.clip(shape)"))
        val chip = java.io.File(dir, "Puzzles.kt").readText().substringAfter("fun StatChip(").substringBefore("KIcon(icon, tint")
        assertTrue("the streak pill's press/focus area is its rounded pill", chip.contains("pressable(shape = RoundedCornerShape(24.dp)"))
        assertTrue(chip.indexOf("pressable(") < chip.indexOf(".padding(horizontal = 14.dp"))
        for (f in listOf("Home.kt", "KidHelp.kt", "Learn.kt", "LearnIsland.kt")) assertTrue("$f round buttons use the shape form", java.io.File(dir, f).readText().contains("pressable(shape ="))
    }

    @Test fun n07_phoneHeroMascotDoesNotTouchTheJustTheLessonKey() {
        val s = mkState(timeUp = false)
        show { HomeScreen(s, {}, {}, {}, {}, {}) }
        val ms = rule.onAllNodesWithTag("heroMascot").fetchSemanticsNodes()
        if (ms.isNotEmpty()) {
            val m = ms[0].boundsInRoot
            val k = rule.onNodeWithContentDescription("Just the lesson").fetchSemanticsNode().boundsInRoot
            assertFalse("mascot $m touches Just the lesson $k", k.overlaps(m))
        }
    }

    private fun pageStoneLabelsAt(fs: Float) {
        val s = mkState(timeUp = false)
        val unit = TestContent.repo.units.first { it.pages != null }
        showAt(fs) { Box(Modifier.width(363.dp)) { PageUnitStrip(s, unit.pages!!, androidx.compose.ui.graphics.Color.Blue, true) {} } }
        val nodes = rule.onAllNodesWithTag("pageStoneLabel").fetchSemanticsNodes()
        assertTrue("there are page stones", nodes.isNotEmpty())
        val w = 363 * rule.density.density
        for (n in nodes) {
            val out = ArrayList<androidx.compose.ui.text.TextLayoutResult>(); n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
            val l = out.first(); val t = l.layoutInput.text.text
            for (i in 0 until l.lineCount - 1) { val e = l.getLineEnd(i); assertTrue("word split at $e in '$t' (font $fs)", e >= t.length || t[e - 1] == ' ' || t[e] == ' ') }
            for (i in 0 until l.lineCount) assertFalse("'$t' cut short (font $fs)", l.isLineEllipsized(i))
            assertTrue("'$t' stays inside the card width", n.boundsInRoot.right <= w + 1f)
        }
    }
    @Test fun n12_pageStoneNamesNeverBreakMidWordOrRunOffTheEdge10() = pageStoneLabelsAt(1.0f)
    @Test fun n12_pageStoneNamesNeverBreakMidWordOrRunOffTheEdge20() = pageStoneLabelsAt(2.0f)

    @Test fun q21_detectiveReasonsAreSpecific() {
        val pos = Position.fromFen("4k3/8/8/7r/1p6/2N5/7P/4K3 w - - 0 1")   // Nc3 is attacked by the b4 pawn; h2 is guarded by nothing but attacked by the rook; king e1
        fun sq(f: Int, r: Int) = r * 8 + f
        assertTrue(detectiveReason(pos, sq(0, 0), false).startsWith("That square is empty"))
        assertTrue(detectiveReason(pos, sq(4, 7), false).startsWith("That piece is not yours"))
        assertTrue(detectiveReason(pos, sq(4, 0), false).startsWith("The king is safe"))
        assertTrue(detectiveReason(pos, sq(2, 2), true).startsWith("You already found"))
        val guarded = Position.fromFen("4k3/8/8/8/1p6/2N5/3P4/4K3 w - - 0 1")   // Nc3 is attacked by b4 but guarded by d2
        assertTrue(detectiveReason(guarded, sq(2, 2), false).contains("guards it"))
        val notAttacked = Position.fromFen("4k3/8/8/8/8/2N5/8/4K3 w - - 0 1")
        assertTrue(detectiveReason(notAttacked, sq(2, 2), false).contains("No enemy can grab"))
    }
    @Test @Config(qualifiers = "w914dp-h363dp-land-420dpi", sdk = [35], application = android.app.Application::class) fun q21_detectiveWrongTapReasonIsOnScreenInLandscape() {
        val s = mkState(timeUp = false)
        show { DetectivePlay(s) {} }
        rule.onNodeWithTag("designBoard").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.5f / 8f, height * 7.5f / 8f)) }; rule.waitForIdle()
        val n = rule.onNodeWithText("That square is empty", substring = true).fetchSemanticsNode()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("reason is on screen without scrolling: ${n.boundsInRoot} in $root", n.boundsInRoot.top >= 0f && n.boundsInRoot.bottom <= root.bottom)
    }

    @Test fun n13_puzzlesTabChipsAllFitTheStripAtFont20() {
        val s = mkState(timeUp = false)
        showAt(2f) { PuzzlesScreen(s) }
        val root = rule.onRoot().fetchSemanticsNode().size
        for (t in listOf("Today", "Collection", "Brain games")) {
            val n = rule.onAllNodesWithText(t)[0].fetchSemanticsNode()
            assertTrue("$t whole at font 2.0: ${n.boundsInRoot} of ${root.width}", n.boundsInRoot.left >= 0f && n.boundsInRoot.right <= root.width - 8 * rule.density.density)
        }
    }

    @Test fun n17_twoPlayerCommentaryCaptionIsGoneOnceTheGameIsOver() {
        val s = mkState(timeUp = false); s.progress.commentary2On = true
        show { TwoPlayerGame(s, false, {}, {}, baseSeconds = 0) }
        fun tapSquare(file: Int, rank: Int) = rule.onNodeWithTag("designBoard").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * (file + 0.5f) / 8f, height * (7 - rank + 0.5f) / 8f)) }
        tapSquare(4, 1); rule.waitForIdle(); tapSquare(4, 3); rule.waitForIdle()
        rule.onNodeWithTag("caption").assertExists()
        rule.onNodeWithText("Controls").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Resign").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithText("Yes, give up").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("twoPlayerResult").assertExists()
        rule.onAllNodesWithTag("caption").assertCountEquals(0)
    }

    @Test @Config(qualifiers = "w1280dp-h690dp-land-xhdpi", sdk = [35], application = android.app.Application::class) fun n18_tabletLandscapeFont13HomeShowsEverythingOnOneScreen() {
        val s = mkState(timeUp = false)
        showAt(1.3f) { HomeScreen(s, {}, {}, {}, {}, {}) }
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val tiles = rule.onAllNodesWithTag("dailyTile").fetchSemanticsNodes()
        assertEquals(3, tiles.size)
        for (t in tiles) assertTrue("Daily puzzles are on the first screen: ${t.boundsInRoot} of $root", t.boundsInRoot.bottom <= root.bottom + 1f)
        val start = rule.onAllNodesWithText("Start").onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue("Start is on the first screen", start.bottom <= root.bottom + 1f)
        rule.onAllNodesWithText("My board").onFirst().fetchSemanticsNode().boundsInRoot.let { assertTrue("My board too: $it", it.bottom <= root.bottom + 1f) }
    }

    @Test fun n14_aWrongMoveSaysSoOnScreenAndASecondTryIsNotCalledFantastic() {
        val s = mkState(timeUp = false)
        val lesson = TestContent.repo.lessons.first { l -> l.steps.any { it.type == "move" && it.fen != null && it.accept.isNotEmpty() } }
        val idx = lesson.steps.indexOfFirst { it.type == "move" && it.fen != null && it.accept.isNotEmpty() }
        val step = lesson.steps[idx]
        val pos = Position.fromFen(step.fen!!)
        val wrong = pos.legalMoves().first { it.uci() !in step.accept && Move.parseUci(it.uci()).uci() !in step.accept }
        val right = Move.parseUci(step.accept.first())
        val flip = pos.turn == 1
        show { LessonPlayer(s, lesson, onExit = {}, reviewSteps = listOf(idx)) }
        fun tapSq(sq: Int) { val f = sq % 8; val r = sq / 8
            rule.onNodeWithTag("designBoard").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * ((if (flip) 7 - f else f) + 0.5f) / 8f, height * ((if (flip) r else 7 - r) + 0.5f) / 8f)) }; rule.waitForIdle() }
        tapSq(wrong.from); tapSq(wrong.to)
        rule.onNodeWithTag("wrongMoveLine").assertExists()
        tapSq(right.from); tapSq(right.to)
        rule.onAllNodesWithTag("wrongMoveLine").assertCountEquals(0)
        rule.onNodeWithText("You got it this time!", substring = true).assertExists()
    }

    @Test @Config(qualifiers = "w914dp-h363dp-land-420dpi", sdk = [35], application = android.app.Application::class) fun n15_landscapeLessonBoardGetsTheFullHeightAndTheHeaderSitsInThePanel() {
        val s = mkState(timeUp = false)
        val lesson = TestContent.repo.lessons.first { l -> l.steps.any { it.type == "move" && it.fen != null && it.accept.isNotEmpty() } }
        val idx = lesson.steps.indexOfFirst { it.type == "move" && it.fen != null && it.accept.isNotEmpty() }
        show { LessonPlayer(s, lesson, onExit = {}, reviewSteps = listOf(idx)) }
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val b = rule.onNodeWithTag("designBoard").fetchSemanticsNode().boundsInRoot
        assertTrue("board is at least 80% of the height: ${b.height} of ${root.height}", b.height >= root.height * 0.8f)
        val h = rule.onNodeWithTag("lessonHeader").fetchSemanticsNode().boundsInRoot
        assertTrue("header is beside the board, not above it: $h vs $b", h.left >= b.right - 1f)
        rule.onNodeWithContentDescription("Close lesson").assertExists()
    }
}
