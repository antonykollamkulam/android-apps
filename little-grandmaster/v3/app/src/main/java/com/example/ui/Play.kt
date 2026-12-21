package com.example.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The Play tab: one TopBar and a Match / Challenges segmented control. Segments share the screen key, so switching never remounts the tab. */
@Composable
fun PlayScreen(state: AppState, dest: Dest, onSegment: (Dest) -> Unit) {
    val help = LocalKidHelp.current
    val header: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TopBar("Play", onHelp = help)
            Segmented(listOf("Match", "Challenges"), if (dest == Dest.CHALLENGES) 1 else 0, TabColors.PLAY.color, Modifier.fillMaxWidth().widthIn(max = 560.dp), icons = listOf(KidIcons.cKnight, KidIcons.cCastle)) { i ->
                onSegment(if (i == 1) Dest.CHALLENGES else Dest.MATCH)
            }
        }
    }
    if (dest == Dest.CHALLENGES) ChallengesScreen(state, header) else MatchScreen(state, header)
}
