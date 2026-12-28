package app.phoneagent

import app.phoneagent.agent.AgentLoop
import app.phoneagent.agent.CommandParser
import app.phoneagent.agent.PromptContext
import app.phoneagent.agent.SpeechAddress
import app.phoneagent.agent.TaskResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLoopTest {
    private fun result(status: String, message: String = "") = TaskResult(status, message, null, null)

    @Test
    fun shortSpokenRepliesAreAnswersWhileAnAskIsPending() {
        for (word in listOf("yes", "no", "ok", "okay", "sure", "Yes.")) {
            assertNull(SpeechAddress.spoken(word))
            assertNull(SpeechAddress.placeName(word))
            assertEquals(word, SpeechAddress.answerReply(word))
        }
        assertEquals("yes", SpeechAddress.answerReply("Tailspin, yes"))
        assertEquals("the second one", SpeechAddress.answerReply("the second one"))
        assertNull(SpeechAddress.answerReply("   "))
        assertNull(SpeechAddress.answerReply("stop"))
    }

    @Test
    fun onlyOrdinaryErrorsAreRecoverable() {
        assertTrue(AgentLoop.isRecoverable(result("error")))
        for (status in listOf("refused", "cancelled", "stopped", "paused", "redirected", "ok")) {
            assertFalse(status, AgentLoop.isRecoverable(result(status)))
        }
    }

    @Test
    fun noProgressIsReportedAsStoppedNotDone() {
        val finished = result("ok", "Tapped \"Search\".\nTapped \"Search\".")
        val stuck = AgentLoop.unfinished(finished, AgentLoop.STUCK)
        assertEquals("stopped", stuck.status)
        assertTrue(stuck.message.startsWith("Stopped because the screen did not change"))
        assertTrue(stuck.message.contains("Tapped \"Search\"."))
        assertFalse(stuck.message.startsWith("Done."))

        val bare = AgentLoop.unfinished(result("ok", "Done."), AgentLoop.TURN_LIMIT)
        assertEquals("stopped", bare.status)
        assertEquals(AgentLoop.TURN_LIMIT, bare.message)

        val halted = AgentLoop.unfinished(result("paused", "Paused because you touched the screen."), AgentLoop.STUCK)
        assertEquals("paused", halted.status)
        assertEquals("Paused because you touched the screen.", halted.message)
    }

    @Test
    fun userReplySurvivesALongGoal() {
        val goal = "Order dinner from the restaurant I liked last week and " + "make sure it is delivered before eight ".repeat(8)
        assertTrue(goal.length > 220)
        val request = AgentLoop.withReply(goal, null, "yes")
        val prompt = PromptContext.prompt(request, "screen", null, "")
        assertTrue(prompt.contains("\nUser reply: yes"))
        assertTrue(prompt.contains("Request: Order dinner"))

        val again = AgentLoop.withReply(goal, "yes", "the second one")
        val (splitGoal, answers) = AgentLoop.splitReply(again)
        assertEquals(goal.trim(), splitGoal)
        assertEquals("yes; the second one", answers)
        assertTrue(PromptContext.prompt(again, null, null, "").contains("User reply: yes; the second one"))

        val plain = PromptContext.prompt("open something", null, null, "")
        assertFalse(plain.contains("User reply:"))
        assertEquals("open something" to null, AgentLoop.splitReply("open something"))
    }

    @Test
    fun pendingAnswerRuleSeparatesAnswersFromNewTasks() {
        fun decide(text: String) = AgentLoop.pendingReply(text, CommandParser.parse(text).steps != null)
        for (answer in listOf("yes", "no", "ok", "sure", "the second one", "Kochi", "book it", "yes please go ahead")) {
            assertTrue(answer, decide(answer) is AgentLoop.PendingReply.Answer)
        }
        assertEquals(AgentLoop.PendingReply.Cancel, decide("cancel"))
        assertEquals(AgentLoop.PendingReply.Cancel, decide("Never mind."))
        assertEquals(AgentLoop.PendingReply.Cancel, decide("new task"))
        assertEquals(AgentLoop.PendingReply.NewTask("search for pizza nearby"), decide("new task: search for pizza nearby"))
        assertEquals(AgentLoop.PendingReply.NewTask("scroll down"), decide("scroll down"))
        assertEquals(AgentLoop.PendingReply.NewTask("open WhatsApp and message mom"), decide("open WhatsApp and message mom"))
        assertEquals(AgentLoop.PendingReply.NewTask("find the nearest pharmacy for me"), decide("find the nearest pharmacy for me"))
    }
}
