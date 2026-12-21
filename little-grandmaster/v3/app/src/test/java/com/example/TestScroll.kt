package com.example

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performSemanticsAction

/** Bounded scroll. performScrollTo on the tall Grown-ups page kept allocating until the heap died. */
fun AndroidComposeTestRule<*, *>.bringText(text: String) {
    repeat(40) {
        try {
            onNodeWithText(text).assertIsDisplayed()
            return
        } catch (_: AssertionError) {
            val nodes = onAllNodes(hasScrollAction())
            val n = nodes.fetchSemanticsNodes().size
            for (i in 0 until n) {
                runCatching { nodes[i].performSemanticsAction(SemanticsActions.ScrollBy) { act -> act(0f, 160f) } }
            }
            mainClock.advanceTimeBy(50)
            waitForIdle()
        }
    }
    throw AssertionError("not on screen: $text")
}
