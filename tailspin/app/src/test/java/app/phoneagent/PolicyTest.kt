package app.phoneagent

import app.phoneagent.agent.ChangedRegion
import app.phoneagent.agent.Conversation
import app.phoneagent.agent.DigestNode
import app.phoneagent.agent.EarlySpeech
import app.phoneagent.agent.ActionSpeed
import app.phoneagent.agent.AllowlistPolicy
import app.phoneagent.agent.AppEntry
import app.phoneagent.agent.AppResolver
import app.phoneagent.agent.CapturePolicy
import app.phoneagent.agent.CommandParser
import app.phoneagent.agent.LineBuffer
import app.phoneagent.agent.ScreenSettle
import app.phoneagent.agent.StreamPump
import app.phoneagent.agent.GuideIntent
import app.phoneagent.agent.ModelReplies
import app.phoneagent.agent.PhoneFeatures
import app.phoneagent.agent.Plan
import app.phoneagent.agent.PromptContext
import app.phoneagent.agent.Provider
import app.phoneagent.agent.SavedLogin
import app.phoneagent.agent.ScreenDigest
import app.phoneagent.agent.ShrinkChoice
import app.phoneagent.agent.Talk
import app.phoneagent.agent.TrainBooking
import app.phoneagent.agent.RequestPlanner
import app.phoneagent.agent.SensitiveAction
import app.phoneagent.agent.SpeechAddress
import app.phoneagent.agent.TapMatch
import app.phoneagent.agent.TimingLog
import app.phoneagent.perception.Bounds
import app.phoneagent.perception.ScreenSnapshot
import app.phoneagent.perception.TreeCompressor
import app.phoneagent.perception.UiNode
import app.phoneagent.remote.IncomingTask
import app.phoneagent.remote.TaskAuth
import app.phoneagent.remote.TaskMessages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyTest {
    private val allowed = setOf("app.calc")
    private val launchers = setOf("com.launcher")

    @Test
    fun refusesAnAppThatIsNotAllowed() {
        val open = AllowlistPolicy.openDecision("com.settings", "Settings", allowed)
        assertTrue(open is AllowlistPolicy.Decision.Refuse)
        assertTrue((open as AllowlistPolicy.Decision.Refuse).message.contains("Settings"))
        assertTrue(open.message.contains("not an allowed app"))

        val read = AllowlistPolicy.readDecision("com.settings", "Settings", allowed, launchers)
        assertTrue(read is AllowlistPolicy.Decision.Refuse)
        assertTrue((read as AllowlistPolicy.Decision.Refuse).message.contains("will not read"))
    }

    @Test
    fun allowsAnAppThatWasSelected() {
        assertTrue(AllowlistPolicy.openDecision("app.calc", "Calculator", allowed) is AllowlistPolicy.Decision.Allow)
        assertTrue(
            AllowlistPolicy.readDecision("app.calc", "Calculator", allowed, launchers) is AllowlistPolicy.Decision.Allow,
        )
    }

    @Test
    fun doesNotReadItsOwnScreens() {
        val read = AllowlistPolicy.readDecision(AllowlistPolicy.OWN_PACKAGE, "Phone Agent", allowed, launchers)
        assertTrue(read is AllowlistPolicy.Decision.Refuse)
        assertTrue((read as AllowlistPolicy.Decision.Refuse).message.contains("does not read"))
    }

    @Test
    fun launcherCanOpenAnAllowedAppAndNothingElse() {
        val read = AllowlistPolicy.readDecision("com.launcher", "Home screen", allowed, launchers)
        assertTrue((read as AllowlistPolicy.Decision.Refuse).message.contains("will not read"))

        val tapAllowed = AllowlistPolicy.actDecision(
            "com.launcher",
            "Home screen",
            allowed,
            launchers,
            "Calculator",
            setOf("Calculator"),
        )
        assertTrue(tapAllowed is AllowlistPolicy.Decision.Allow)

        val tapOther = AllowlistPolicy.actDecision(
            "com.launcher",
            "Home screen",
            allowed,
            launchers,
            "Settings",
            setOf("Calculator"),
        )
        assertTrue(tapOther is AllowlistPolicy.Decision.Refuse)
    }

    @Test
    fun confirmsSendPostDeleteAndPay() {
        assertTrue(SensitiveAction.requiresConfirmation("Send"))
        assertTrue(SensitiveAction.requiresConfirmation("Post"))
        assertTrue(SensitiveAction.requiresConfirmation("Delete"))
        assertTrue(SensitiveAction.requiresConfirmation("Pay"))
        assertTrue(SensitiveAction.requiresConfirmation("Purchase"))
        assertTrue(SensitiveAction.requiresConfirmation("Send message"))
        assertFalse(SensitiveAction.requiresConfirmation("1"))
        assertFalse(SensitiveAction.requiresConfirmation("Poster"))
        assertFalse(SensitiveAction.requiresConfirmation("Settings"))
        assertFalse(SensitiveAction.requiresConfirmation("a".repeat(49) + " send"))
    }

    @Test
    fun confirmsPasswordAndCodeFields() {
        assertTrue(SensitiveAction.isCredentialPrompt("Password"))
        assertTrue(SensitiveAction.isCredentialPrompt("Verification code"))
        assertTrue(SensitiveAction.isCredentialPrompt("PIN"))
        assertFalse(SensitiveAction.isCredentialPrompt("Message"))
        assertFalse(SensitiveAction.isCredentialPrompt(""))
    }

    @Test
    fun refusesSettingsInstallerAndPermissionDialogsUnlessSelected() {
        val settings = AllowlistPolicy.readDecision(
            AllowlistPolicy.SETTINGS_PACKAGE,
            "Settings",
            allowed,
            launchers,
        )
        assertTrue((settings as AllowlistPolicy.Decision.Refuse).message.contains("Settings"))
        assertTrue(settings.message.contains("not an allowed app"))

        val installer = AllowlistPolicy.openDecision(
            "com.android.packageinstaller",
            "Package installer",
            allowed,
        )
        assertTrue((installer as AllowlistPolicy.Decision.Refuse).message.contains("installer"))

        val permission = AllowlistPolicy.readDecision(
            "com.google.android.permissioncontroller",
            "Permission controller",
            allowed,
            launchers,
        )
        assertTrue((permission as AllowlistPolicy.Decision.Refuse).message.contains("permission dialog"))

        val chosen = AllowlistPolicy.readDecision(
            "com.google.android.permissioncontroller",
            "Permission controller",
            setOf("com.google.android.permissioncontroller"),
            launchers,
        )
        assertTrue(chosen is AllowlistPolicy.Decision.Allow)
    }

    @Test
    fun screenshotsOnlyWhenTheTreeIsEmpty() {
        assertFalse(CapturePolicy.shouldCapture(4))
        assertTrue(CapturePolicy.shouldCapture(0))
    }

    @Test
    fun timingLogNamesTheStepAndNotTheSecret() {
        val log = TimingLog()
        log.add(TimingLog.Row("back", 0, 1, 12, 40))
        val secret = "pa-secret-key-should-not-appear"
        assertTrue(log.summary().contains("back observe 0ms, decide 1ms, act 12ms, settle 40ms"))
        assertFalse(log.summary().contains(secret))
    }

    @Test
    fun parsesASpokenRequest() {
        val parsed = CommandParser.parse("open the Calculator app then read the screen")
        assertEquals(2, parsed.steps?.size)
        assertEquals("open", parsed.steps?.get(0)?.op)
        assertEquals("Calculator", parsed.steps?.get(0)?.app)
        assertEquals("describe", parsed.steps?.get(1)?.op)
    }

    @Test
    fun rejectsAnUnknownRequest() {
        val parsed = CommandParser.parse("book a table then tap Send")
        assertNull(parsed.steps)
        assertTrue(parsed.error!!.contains("book a table"))
    }

    @Test
    fun tapStripsTheWordButton() {
        assertEquals(95, TapMatch.score("Send button", "Send", exactOnly = false))
        assertEquals(100, TapMatch.score("Send", "Send", exactOnly = true))
        assertEquals(0, TapMatch.score("Send button", "Send", exactOnly = true))
    }

    @Test
    fun resolvesTheShortestMatchingAppName() {
        val apps = listOf(
            AppEntry("a.calculator", "Calculator"),
            AppEntry("a.calc.extra", "Calculator Plus"),
        )
        assertEquals("a.calculator", AppResolver.resolve("Calculator", apps)?.packageName)
        assertEquals("a.calc.extra", AppResolver.resolve("Plus", apps)?.packageName)
    }

    @Test
    fun passwordTextIsNotDescribed() {
        val secret = UiNode(
            windowId = 1,
            path = emptyList(),
            className = "android.widget.EditText",
            text = "p@ssword",
            contentDescription = null,
            hint = "Password",
            viewId = null,
            bounds = Bounds(0, 0, 100, 40),
            editable = true,
            password = true,
        )
        val snapshot = ScreenSnapshot("app.demo", 100, 100, listOf(secret))
        val text = TreeCompressor.compress(snapshot).text
        assertFalse(text.contains("p@ssword"))
    }

    @Test
    fun parsesARemoteTaskAndIgnoresResults() {
        val key = "device-key-for-tests"
        val task = TaskMessages.parseTask(
            "task",
            """{"id":"9","key":"$key","command":"open Sandbox then tap Send"}""",
            key,
        )
        assertTrue(task is IncomingTask.Ready)
        assertEquals("9", (task as IncomingTask.Ready).id)
        assertEquals(listOf("open", "tap"), task.steps.map { it.op })

        val steps = TaskMessages.parseTask(
            "task",
            """{"id":"3","key":"$key","steps":[{"op":"describe"},{"op":"screenshot"}]}""",
            key,
        )
        assertTrue(steps is IncomingTask.Ready)

        assertNull(TaskMessages.parseTask("result:3", """{"id":"3","key":"$key","status":"ok"}""", key))
        val poll = TaskMessages.parsePoll(
            """{"id":"abc","time":10,"event":"message","title":"task","message":"hi"}""" + "\n" +
                """{"id":"def","time":11,"event":"keepalive"}""",
        )
        assertEquals(1, poll.size)
        assertEquals("abc", poll[0].id)
    }

    @Test
    fun rejectsATaskThatIsNotAuthenticated() {
        val expected = "the-real-device-key"
        val wrong = "attacker-supplied-key"
        val missing = TaskMessages.parseTask(
            "task",
            """{"id":"9","command":"open Settings"}""",
            expected,
        )
        assertTrue(missing is IncomingTask.Invalid)
        assertEquals(TaskMessages.UNAUTHENTICATED, (missing as IncomingTask.Invalid).message)
        assertFalse(missing.message.contains(expected))

        val forged = TaskMessages.parseTask(
            "task",
            """{"id":"9","key":"$wrong","command":"open Settings"}""",
            expected,
        )
        assertTrue(forged is IncomingTask.Invalid)
        assertFalse((forged as IncomingTask.Invalid).message.contains(wrong))
        assertFalse(forged.message.contains(expected))
        assertFalse(TaskAuth.matches(expected, wrong))
        assertTrue(TaskAuth.matches(expected, expected))
        assertFalse(TaskAuth.matches("", expected))
    }

    @Test
    fun guidesInsteadOfTappingAndCanActOnTheSameControl() {
        val where = CommandParser.parse("Where do I turn on dark mode?")
        assertEquals("guide", where.steps?.single()?.op)
        assertEquals("point", where.steps?.single()?.direction)
        assertEquals("dark mode", where.steps?.single()?.text)

        val circle = CommandParser.parse("circle the layer mask")
        assertEquals("circle", circle.steps?.single()?.direction)
        assertEquals("layer mask", circle.steps?.single()?.text)

        val act = CommandParser.parse("Can you turn on dark mode?")
        assertEquals("tap", act.steps?.single()?.op)
        assertEquals("dark mode", act.steps?.single()?.text)

        val follow = CommandParser.parse("Can you turn it on for me?")
        assertEquals("@last", follow.steps?.single()?.text)
        assertEquals("dark mode", GuideIntent.target("turn on dark mode"))
    }

    @Test
    fun phoneFeaturesAreOffUntilSelected() {
        val volume = CommandParser.parse("volume up")
        assertEquals("volume", volume.steps?.single()?.feature)
        assertTrue(PhoneFeatures.featureDecision("volume", emptySet()) is AllowlistPolicy.Decision.Refuse)
        assertTrue(PhoneFeatures.featureDecision("volume", setOf("volume")) is AllowlistPolicy.Decision.Allow)

        val inside = PhoneFeatures.backDecision("app.calc", setOf("app.calc"), emptySet())
        assertTrue(inside is AllowlistPolicy.Decision.Allow)
        val outside = PhoneFeatures.backDecision("com.android.settings", emptySet(), emptySet())
        assertTrue(outside is AllowlistPolicy.Decision.Refuse)
        assertTrue((outside as AllowlistPolicy.Decision.Refuse).message.contains("Back"))
    }

    @Test
    fun shareAndDeleteAskBeforeTheyRun() {
        assertTrue(SensitiveAction.requiresConfirmation("Share"))
        assertTrue(SensitiveAction.requiresConfirmation("Forward"))
        assertTrue(SensitiveAction.requiresConfirmation("Permanently delete"))
    }

    @Test
    fun speedAndModelsStayLocalUntilAKeyExists() {
        assertEquals(700L, ActionSpeed.settleMs(ActionSpeed.DELIBERATE))
        assertEquals(300L, ActionSpeed.settleMs(ActionSpeed.BALANCED))
        assertEquals(80L, ActionSpeed.settleMs(ActionSpeed.FAST))
        assertEquals(4, Provider.entries.size)

        var called = false
        val planner = RequestPlanner { _, _, _ ->
            called = true
            "scroll down"
        }
        val local = planner.plan("scroll down", Provider.GEMINI, "secret-key", "screen", "be brief")
        assertTrue(local is Plan.Ready)
        assertFalse((local as Plan.Ready).viaModel)
        assertFalse(called)

        val missing = planner.plan("file this somewhere nice", Provider.OPENAI, null, null, "")
        assertTrue(missing is Plan.NeedKey)
        assertFalse((missing as Plan.NeedKey).message.contains("secret"))
        assertFalse(called)

        val reply = ModelReplies.commands("open Sandbox\ntap Send")
        assertEquals(listOf("open", "tap"), reply.steps?.map { it.op })
        val gemini = ModelReplies.textFromGemini(
            """{"candidates":[{"content":{"parts":[{"text":"scroll down"}]}}]}""",
        )
        assertEquals("scroll down", gemini)
    }

    @Test
    fun anUnparsedRemoteCommandNeedsAModelAndDoesNotEchoTheKey() {
        val key = "device-key-for-tests"
        val task = TaskMessages.parseTask(
            "task",
            """{"id":"4","key":"$key","command":"file this somewhere nice"}""",
            key,
        )
        assertTrue(task is IncomingTask.NeedsModel)
        assertEquals("file this somewhere nice", (task as IncomingTask.NeedsModel).command)
        assertFalse(task.command.contains(key))
    }

    @Test
    fun speechIgnoresBackgroundAndKeepsARealRequest() {
        assertEquals("volume up", SpeechAddress.spoken("Hey Tailspin, volume up"))
        assertEquals("open Clock", SpeechAddress.spoken("open Clock"))
        assertNull(SpeechAddress.spoken("yeah"))
        assertNull(SpeechAddress.spoken("did you see that game"))
        assertNull(SpeechAddress.spoken("Tailspin"))
        assertEquals("scroll down", SpeechAddress.typed("Tailspin, scroll down"))
    }

    @Test
    fun marksMediaAndUndoAreCommandsThatDoNotChangeADisallowedAppByThemselves() {
        assertEquals("note", CommandParser.parse("write check the total")?.steps?.single()?.direction)
        assertEquals("enlarge", CommandParser.parse("enlarge the note")?.steps?.single()?.direction)
        assertEquals("red", CommandParser.parse("recolour red")?.steps?.single()?.text)
        assertEquals("erase", CommandParser.parse("erase the mark")?.steps?.single()?.op)
        assertEquals("left", CommandParser.parse("swipe left")?.steps?.single()?.direction)
        assertEquals("undo", CommandParser.parse("undo")?.steps?.single()?.op)
        assertEquals("pause", CommandParser.parse("pause the video")?.steps?.single()?.direction)
        assertEquals("seek_forward", CommandParser.parse("seek forward")?.steps?.single()?.direction)
        assertEquals("seek_back", CommandParser.parse("rewind")?.steps?.single()?.direction)
        assertEquals("type", CommandParser.parse("type hello")?.steps?.single()?.op)
    }

    @Test
    fun changedRegionSendsOnlyWhatMovedAndDropsPasswordText() {
        val full = app.phoneagent.perception.Bounds(0, 0, 1000, 2000)
        val search = ChangedRegion.Node("search", "Search", app.phoneagent.perception.Bounds(10, 10, 80, 40), false)
        val secret = ChangedRegion.Node("pw", "password field", app.phoneagent.perception.Bounds(10, 100, 200, 160), false)
        val first = ChangedRegion.diff(null, listOf(search, secret), 1000, 2000)
        assertTrue(first.fullScreen)
        assertFalse(first.labels.any { it.contains("hunter2") })
        val again = ChangedRegion.diff(listOf(search, secret), listOf(search, secret), 1000, 2000)
        assertTrue(again.nothingRelevant)
        val moved = search.copy(bounds = app.phoneagent.perception.Bounds(10, 400, 80, 440))
        val third = ChangedRegion.diff(listOf(search, secret), listOf(moved, secret), 1000, 2000)
        assertFalse(third.nothingRelevant)
        assertFalse(third.fullScreen)
        assertTrue(third.crop != null && third.crop != full)
        assertTrue(third.changedChars < third.fullChars || third.labels.size < 2)
    }

    @Test
    fun digestDropsDecorativeAndDuplicateNodes() {
        val box = app.phoneagent.perception.Bounds(0, 0, 40, 20)
        val nodes = listOf(
            DigestNode("a", "button", "Search", box, true, false, false, false),
            DigestNode("b", "button", "Search", box, true, false, false, false),
            DigestNode("c", "view", "", app.phoneagent.perception.Bounds(0, 30, 10, 40), false, false, false, false),
            DigestNode("d", "edit", "password field", app.phoneagent.perception.Bounds(0, 50, 80, 80), false, true, false, true),
        )
        val text = ScreenDigest.text(ScreenDigest.lines(nodes))
        assertFalse(text.contains("hunter2"))
        assertTrue(text.contains("password field"))
        assertEquals(1, text.lines().count { it.contains("Search") })
        assertFalse(text.lines().any { it.startsWith("3 ") && it.contains("\"\"") })
    }

    @Test
    fun promptSendsTheChangeAndNotTheOldScreen() {
        val old = "app: example | screen 1000x2000\n" + "Button \"padding\" clickable\n".repeat(40)
        val changed = "1 button \"Search\" 20,40 tap"
        val prompt = PromptContext.prompt("find a train", changed, "Opened Google.", "")
        assertTrue(prompt.contains("find a train"))
        assertTrue(prompt.contains(changed))
        assertFalse(prompt.contains(old))
        assertTrue(PromptContext.bytes("find a train", changed, "Opened Google.", "") < old.toByteArray().size)
        assertTrue(ShrinkChoice.shrink(shrinkMs = 4, plainMs = 20))
        assertFalse(ShrinkChoice.shrink(shrinkMs = 30, plainMs = 20))
    }

    @Test
    fun bookTrainAsksWhereAndRefusesADisallowedAppWithoutAPassword() {
        assertNull(TrainBooking.parse("book train ticket")?.destination)
        assertEquals("Delhi", TrainBooking.parse("book train ticket to Delhi")?.destination)
        val apps = listOf(
            AppEntry("com.google.android.googlequicksearchbox", "Google"),
            AppEntry("cris.org.in.prs.ima", "IRCTC"),
        )
        assertTrue(TrainBooking.pickGoogle(apps, emptySet()) is TrainBooking.Pick.NotAllowed)
        assertTrue(TrainBooking.pickIrctc(apps, emptySet()) is TrainBooking.Pick.NotAllowed)
        val refusal = TrainBooking.googleRefusal("Google") + TrainBooking.irctcRefusal("IRCTC") +
            TrainBooking.TYPE_YOURSELF + TrainBooking.OTP + TrainBooking.SAVED_LOGIN
        assertFalse(refusal.contains("hunter2"))
        assertEquals("IRCTC trains to Delhi", TrainBooking.searchQuery("Delhi"))
        assertEquals("stop", CommandParser.parse("stop")?.steps?.single()?.op)
        assertEquals("train", CommandParser.parse("book train ticket")?.steps?.single()?.op)
        assertNull(CommandParser.parse("book train ticket")?.steps?.single()?.text)
        val chrome = listOf(AppEntry("com.android.chrome", "Chrome"))
        assertTrue(TrainBooking.pickGoogle(chrome, emptySet()) is TrainBooking.Pick.NotAllowed)
        val firefox = listOf(AppEntry("org.mozilla.firefox", "Firefox"))
        assertTrue(TrainBooking.pickGoogle(firefox, setOf("org.mozilla.firefox")) is TrainBooking.Pick.NotInstalled)
        val browser = TrainBooking.pickBrowser(firefox, setOf("org.mozilla.firefox"))
        assertTrue(browser is TrainBooking.Pick.Open)
        assertEquals("Firefox", (browser as TrainBooking.Pick.Open).app.label)
        assertTrue(TrainBooking.MISSING_SEARCH.contains("Google is not installed"))
        assertTrue(TrainBooking.MISSING_SEARCH.contains("no browser"))
        assertFalse(TrainBooking.MISSING_SEARCH.contains("password"))
    }

    @Test
    fun aCommandLineIsReadyBeforeTheRestOfTheStreamIsRead() {
        assertFalse(ScreenSettle.ready(visible = false, quietMs = 10_000, sinceVisibleMs = 10_000))
        assertFalse(ScreenSettle.ready(visible = true, quietMs = 10, sinceVisibleMs = 10))
        assertTrue(ScreenSettle.ready(visible = true, quietMs = ScreenSettle.QUIET_MS, sinceVisibleMs = 0))
        assertTrue(ScreenSettle.ready(visible = true, quietMs = 10, sinceVisibleMs = ScreenSettle.BUSY_CAP_MS))
        assertTrue(ScreenSettle.QUIET_MS < 8_000)
        assertTrue(ScreenSettle.BUSY_CAP_MS < 8_000)

        val first = "data: {\"choices\":[{\"delta\":{\"content\":\"open Sandbox\\n\"}}]}\n\n"
        val second = "data: {\"choices\":[{\"delta\":{\"content\":\"tap Send\\n\"}}]}\n\n"
        var firstHandled = false
        val reader = object : java.io.Reader() {
            var phase = 0
            override fun read(cbuf: CharArray, off: Int, len: Int): Int {
                val chunk = when (phase) {
                    0 -> first
                    1 -> {
                        check(firstHandled)
                        second
                    }
                    else -> return -1
                }
                phase++
                val chars = chunk.toCharArray()
                check(len >= chars.size)
                chars.copyInto(cbuf, off)
                return chars.size
            }

            override fun close() = Unit
        }
        val lines = LineBuffer()
        val got = ArrayList<String>()
        StreamPump.pump(reader, Provider.OPENAI, { false }) { delta ->
            for (line in lines.push(delta)) {
                got.add(line)
                if (line == "open Sandbox") firstHandled = true
            }
        }
        assertEquals(listOf("open Sandbox", "tap Send"), got)
        val partial = LineBuffer()
        assertTrue(partial.push("open Sand").isEmpty())
        assertEquals(listOf("open Sandbox"), partial.push("box\n"))
    }

    @Test
    fun talkStaysShortAndFollowUpsUseTheLastList() {
        assertEquals("Where?", Talk.ack("book train ticket"))
        assertEquals("Going back.", Talk.ack("go back"))
        assertEquals("On it.", Talk.ack("do the thing"))
        val spoken = Talk.reply("Scrolled down.\nregion nodes 1/4, text 3 vs 20 chars\npayload 0 bytes\nscroll observe 1ms, decide 1ms, act 2ms, settle 3ms")
        assertEquals("Scrolled down.", spoken)
        assertEquals("Search", Conversation.target("the second one", listOf("Home", "Search", "Pay")))
        assertEquals("scroll down", EarlySpeech.firstSafe("scroll down"))
        assertNull(EarlySpeech.firstSafe("tap Pay"))
        assertTrue(SpeechAddress.isStop("hey tailspin stop"))
        assertEquals("Pune", SpeechAddress.placeName("Pune"))
        assertNull(SpeechAddress.placeName("yeah"))
        assertTrue(SavedLogin.isAutofillPackage("com.google.android.gms", null))
        assertFalse(SavedLogin.isAutofillPackage("app.phoneagent", "com.google.android.gms"))
    }

    @Test
    fun streamingPreservesWhitespaceNewlinesAndRepeatedTokens() {
        val chunks = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"open\"}}]}\n\n",
            "data: {\"choices\":[{\"delta\":{\"content\":\" \"}}]}\n\n",
            "data: {\"choices\":[{\"delta\":{\"content\":\"Calculator\"}}]}\n\n",
            "data: {\"choices\":[{\"delta\":{\"content\":\"\\n\"}}]}\n\n",
            "data: {\"choices\":[{\"delta\":{\"content\":\"type\"}}]}\n\n",
            "data: {\"choices\":[{\"delta\":{\"content\":\" \"}}]}\n\n",
            "data: {\"choices\":[{\"delta\":{\"content\":\"1\"}}]}\n\n",
            "data: {\"choices\":[{\"delta\":{\"content\":\"1\"}}]}\n\n",
            "data: {\"choices\":[{\"delta\":{\"content\":\"0\"}}]}\n\n",
            "data: {\"choices\":[{\"delta\":{\"content\":\"0\"}}]}\n\n",
            "data: {\"choices\":[{\"delta\":{\"content\":\"\\n\"}}]}\n\n",
            "data: [DONE]\n\n",
        ).joinToString("")
        val lines = LineBuffer()
        val got = ArrayList<String>()
        StreamPump.pump(java.io.StringReader(chunks), Provider.OPENAI, { false }) { delta ->
            got.addAll(lines.push(delta))
        }
        got.addAll(lines.finish())
        assertEquals(listOf("open Calculator", "type 1100"), got)

        val claudeChunks = listOf(
            "data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"tap\"}}\n\n",
            "data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\" \"}}\n\n",
            "data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"5\"}}\n\n",
            "data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"5\"}}\n\n",
            "data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"\\n\"}}\n\n",
        ).joinToString("")
        val claudeLines = LineBuffer()
        val claudeGot = ArrayList<String>()
        StreamPump.pump(java.io.StringReader(claudeChunks), Provider.CLAUDE, { false }) { delta ->
            claudeGot.addAll(claudeLines.push(delta))
        }
        claudeGot.addAll(claudeLines.finish())
        assertEquals(listOf("tap 55"), claudeGot)

        // Malformed Claude JSON returns null instead of throwing
        assertNull(ModelReplies.textFromClaude("not-json"))
    }

    @Test
    fun geminiSkipsThoughtPartsAndPreservesWhitespaceDeltas() {
        val withThought = """{"candidates":[{"content":{"parts":[{"text":"internal reasoning","thought":true},{"text":"scroll down"}]}}]}"""
        assertEquals("scroll down", ModelReplies.textFromGemini(withThought))
        assertEquals("scroll down", ModelReplies.deltaFromGemini(withThought))

        val onlyThought = """{"candidates":[{"content":{"parts":[{"text":"thinking...","thought":true}]}}]}"""
        assertNull(ModelReplies.textFromGemini(onlyThought))
        assertNull(ModelReplies.deltaFromGemini(onlyThought))

        val newlineDelta = """{"candidates":[{"content":{"parts":[{"text":"\n"}]}}]}"""
        assertEquals("\n", ModelReplies.deltaFromGemini(newlineDelta))
    }

    @Test
    fun trainBookingPrefersAllowedMatchingAppOverDisallowedOne() {
        val apps = listOf(
            AppEntry("com.google.android.googlequicksearchbox", "Google"),
            AppEntry("com.android.chrome", "Chrome"),
        )
        // Google is listed first and disallowed, Chrome is allowed -> must pick Chrome
        val picked = TrainBooking.pickGoogle(apps, setOf("com.android.chrome"))
        assertTrue(picked is TrainBooking.Pick.Open)
        assertEquals("com.android.chrome", (picked as TrainBooking.Pick.Open).app.packageName)
    }

    @Test
    fun multiTurnPromptIncludesAllowedAppsFeaturesFrontAndHistory() {
        val prompt = PromptContext.prompt(
            request = "order masala dosa",
            region = "1 button \"Search\" 20,40 tap",
            lastResult = null,
            instructions = "confirm before paying",
            allowedApps = listOf("Swiggy", "Chrome", "WhatsApp"),
            currentApp = "Swiggy",
            history = listOf("Opened Swiggy.", "Tapped \"Food\"."),
            allowedFeatures = listOf("Volume", "Back"),
        )
        assertTrue(prompt.contains("Allowed apps: Swiggy, Chrome, WhatsApp"))
        assertTrue(prompt.contains("Allowed features: Volume, Back"))
        assertTrue(prompt.contains("Front: Swiggy"))
        assertTrue(prompt.contains("1. Opened Swiggy."))
        assertTrue(prompt.contains("2. Tapped \"Food\"."))
        assertTrue(prompt.contains("done <summary>"))
        assertTrue(prompt.contains("ask <question for user>"))
    }

    @Test
    fun modelDirectivesParseDoneAskAndWait() {
        val done = ModelReplies.directive("done Added masala dosa to cart.")
        assertTrue(done is app.phoneagent.agent.ModelDirective.Done)
        assertEquals("Added masala dosa to cart.", (done as app.phoneagent.agent.ModelDirective.Done).summary)

        val bareDone = ModelReplies.directive("done")
        assertTrue(bareDone is app.phoneagent.agent.ModelDirective.Done)
        assertEquals("Done.", (bareDone as app.phoneagent.agent.ModelDirective.Done).summary)

        val ask = ModelReplies.directive("ask Which restaurant should I pick?")
        assertTrue(ask is app.phoneagent.agent.ModelDirective.Ask)
        assertEquals("Which restaurant should I pick?", (ask as app.phoneagent.agent.ModelDirective.Ask).question)

        val waitSec = ModelReplies.directive("wait 2")
        assertTrue(waitSec is app.phoneagent.agent.ModelDirective.Wait)
        assertEquals(2000L, (waitSec as app.phoneagent.agent.ModelDirective.Wait).ms)

        val waitMs = ModelReplies.directive("wait 1500")
        assertTrue(waitMs is app.phoneagent.agent.ModelDirective.Wait)
        assertEquals(1500L, (waitMs as app.phoneagent.agent.ModelDirective.Wait).ms)

        assertNull(ModelReplies.directive("open Swiggy"))
        assertNull(ModelReplies.directive("tap Search"))
    }
}
