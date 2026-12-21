package com.example

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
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
import java.io.File

/** First-launch tour + Help: behaviour checks and the guide_ screenshots (phone portrait, plus landscape tour shots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-port-xhdpi", sdk = [35], application = android.app.Application::class)
class GuideTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val out = File("../screenshots").apply { mkdirs() }

    private fun state(kv: MemoryKeyValue = MemoryKeyValue(), stars: Int = 12): AppState {
        if (kv.get("progress") == null) { val p = Progress(); p.rollDay(Course.epochDay()); p.totalStars = stars
            p.masteryPassed += "p1u1"; TestContent.repo.unit("p1u1").lessons.forEach { p.lessonStars[it] = 3 }; kv.put("progress", p.toJson()) }
        return AppState(ApplicationProvider.getApplicationContext(), TestContent.repo, kv, EngineService(null), null, null)
    }

    private fun show(s: AppState, step: Int = 0, dest: Dest = Dest.LEARN, help: Boolean = false, unlocked: Boolean = false) {
        rule.mainClock.autoAdvance = false
        rule.setContent { KidTheme { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Kid.bg, Kid.bg2)))) {
            ChessSparksApp(s, dest, tickEnabled = false, tourStartStep = step, initialHelp = help, parentsUnlocked = unlocked, parentsMore = unlocked) } } }
        rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
    }

    private fun shot(name: String) {
        rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        var holder: Bitmap? = null
        rule.runOnUiThread { val v = rule.activity.window.decorView
            holder = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) } }
        File(out, "$name.png").outputStream().use { holder!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun tourShownOnceAndKeepsProgress() {
        val kv = MemoryKeyValue()
        val s = state(kv)
        val before = kv.get("progress")
        assertFalse(s.tourSeen)
        show(s)
        rule.onNodeWithText("Step 1 of ${Tour.steps.size}").assertIsDisplayed()
        rule.onNodeWithText("Skip tour").performClick(); rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        assertTrue(s.tourSeen)
        assertEquals(before, kv.get("progress"))
        // A restart with the same storage: no tour, progress intact.
        val again = state(kv)
        assertTrue(again.tourSeen); assertEquals(12, again.progress.totalStars)
    }

    @Test fun upgradingUserWithoutFlagSeesTour() {
        val kv = MemoryKeyValue()
        val p = Progress(); p.totalStars = 300; kv.put("progress", p.toJson())   // v2.1 data: progress but no tour key
        assertFalse(state(kv).tourSeen)
    }

    @Test fun nextBackAndProgress() {
        val s = state(); show(s)
        rule.onNodeWithText("Next").performClick(); rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Step 2 of ${Tour.steps.size}").assertIsDisplayed()
        rule.onNodeWithText("To get there: tap Learn at the bottom of the screen.").assertIsDisplayed()
        rule.onNodeWithText("Back").performClick(); rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Step 1 of ${Tour.steps.size}").assertIsDisplayed()
        rule.onNodeWithText("Back").assertDoesNotExist()   // v2.3: no dead Back button on step 1
    }

    @Test fun phoneMoreWording() {
        assertEquals("To get there: tap Play at the bottom of the screen, then Challenges.", Tour.howTo(Tour.steps.first { it.dest == Dest.CHALLENGES }, NavMode.BAR))
        assertEquals("To get there: tap Play on the left of the screen, then Challenges.", Tour.howTo(Tour.steps.first { it.dest == Dest.CHALLENGES }, NavMode.RAIL))
        assertEquals("HOME", Tour.targetKey(Tour.steps.first { it.dest == Dest.PARENTS }, NavMode.RAIL_COMPACT))
        // Every main destination has a step.
        assertEquals(Dest.values().toSet(), Tour.steps.mapNotNull { it.dest }.toSet())
    }

    @Test fun replayFromParents() {
        val s = state(); s.tourSeen = true
        show(s, dest = Dest.PARENTS, unlocked = true)
        rule.bringText("Show the tour again"); rule.onNodeWithText("Show the tour again").performSemanticsAction(SemanticsActions.OnClick); rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        rule.onNodeWithText("Step 1 of ${Tour.steps.size}").assertIsDisplayed()
    }

    @Test fun guide01() { show(state(), 0); shot("guide_01_tour_step1_portrait") }
    @Test fun guide02() { show(state(), 3); shot("guide_02_tour_step4_match_portrait") }
    @Test fun guide02b() { show(state(), 4); shot("guide_02b_tour_step5_challenges_more_portrait") }
    @Test fun guide03() { show(state(), Tour.steps.lastIndex); shot("guide_03_tour_last_step_portrait") }
    @Test fun guide04() { val s = state(); s.tourSeen = true; show(s, dest = Dest.PARENTS, help = true); shot("guide_04_help_top_portrait") }
    @Test fun guide05() { val s = state(); s.tourSeen = true; show(s, dest = Dest.PARENTS, unlocked = true); shot("guide_05_settings_replay_button_portrait") }
    private fun fresh(): AppState { val kv = MemoryKeyValue(); val p = Progress(); p.rollDay(Course.epochDay()); kv.put("progress", p.toJson())
        return AppState(ApplicationProvider.getApplicationContext(), TestContent.repo, kv, EngineService(null), null, null) }
    @Test fun guide08() { val s = fresh(); s.tourSeen = true; show(s); shot("guide_08_learn_after_tour_new_user_portrait") }
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    @Test fun guide09() { val s = fresh(); s.tourSeen = true; show(s); shot("guide_09_learn_after_tour_new_user_tablet") }
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    @Test fun guide10() { val s = fresh(); show(s); shot("guide_10_tour_step1_new_user_tablet") }
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    @Test fun guide06() { show(state(), 5); shot("guide_06_tour_step6_gm_tablet_landscape") }
    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test fun guide07() { show(state(), 7); shot("guide_07_tour_step8_parents_phone_landscape") }

    // ---- v2.3 audio gate ----
    private fun plays() = org.robolectric.shadows.ShadowLog.getLogsForTag("LGAudio").filter { it.msg.startsWith("PLAY") }.map { it.msg }
    @Test fun audio11_silentLaunchWithTour() {
        org.robolectric.shadows.ShadowLog.clear()
        val s = fresh(); show(s); rule.waitForIdle(); Thread.sleep(300); rule.waitForIdle()
        assertTrue("tour open", s.tourOpen)
        assertEquals("nothing may play at launch", emptyList<String>(), plays())
        s.say("before any touch"); s.sound(com.example.audio.Sfx.Kind.TAP)
        assertEquals(emptyList<String>(), plays())
        s.audioUnlocked = true
        s.say("while tour is open"); assertEquals("tour blocks automatic speech", emptyList<String>(), plays())
        s.sayRequested("read aloud tapped"); assertEquals(1, plays().size)
    }
    @Test fun audio12_screensOpenSilently() {
        org.robolectric.shadows.ShadowLog.clear()
        val s = fresh(); s.tourSeen = true; show(s); rule.waitForIdle()
        assertFalse(s.tourOpen)
        s.audioUnlocked = true
        for (t in listOf("Puzzles", "Play", "Masters")) { rule.onNodeWithText(t).performClick(); rule.mainClock.advanceTimeBy(800); rule.waitForIdle() }
        assertEquals("opening a screen must not speak", emptyList<String>(), plays())
        s.say("lesson line"); assertEquals(1, plays().size)
    }
}
