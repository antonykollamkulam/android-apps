package com.example.ui

import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.Phrases
import com.example.chess.Game
import com.example.chess.P
import com.example.data.Challenge

object ChallengeRules {
    fun unlocked(state: AppState, c: Challenge) = state.content.lesson(c.unlock)?.let { state.course.lessonDone(state.progress, it) } == true
    fun stars(c: Challenge, kidMoves: Int) = when { kidMoves <= c.par -> 3; kidMoves <= c.par + (c.maxMoves - c.par + 1) / 2 -> 2; else -> 1 }

    /**
     * Judges a challenge game after every move. Returns the winner (kid colour = success) or null to keep playing.
     * mate: checkmate within maxMoves. promote: a kid pawn reaches the last rank. draw / survive: last maxMoves kid moves
     * without being mated (draw: and without the opponent promoting). win: checkmate, or the engine sees a decisive edge (checked by the caller).
     */
    fun judge(c: Challenge, g: Game, kidMoves: Int, decisive: Boolean): Int? {
        val kid = c.kidColor; val opp = 1 - kid
        val w = g.winner()
        val lastKidMoveDone = g.position.turn == opp
        when (c.goal) {
            "mate" -> { if (w == kid) return kid; if (w != null) return opp; if (kidMoves >= c.maxMoves && lastKidMoveDone) return opp }
            "promote" -> {
                val m = g.lastMove
                if (m != null && m.promo != 0 && P.color(g.positionAt(g.ply - 1).at(m.from)) == kid) return kid
                if (w != null) return if (w == kid) kid else opp
                if (kidMoves >= c.maxMoves && lastKidMoveDone) return opp
            }
            "draw" -> {
                val m = g.lastMove
                if (m != null && m.promo != 0 && P.color(g.positionAt(g.ply - 1).at(m.from)) == opp) return opp
                if (w == -1 || w == kid) return kid
                if (w == opp) return opp
                if (kidMoves >= c.maxMoves && lastKidMoveDone) return kid
            }
            "survive" -> {
                if (w == opp) return opp
                if (w != null) return kid
                if (kidMoves >= c.maxMoves && lastKidMoveDone) return if (!decisiveAgainst(g, kid)) kid else opp
            }
            "win" -> { if (w == kid || decisive) return kid; if (w != null) return opp; if (kidMoves >= c.maxMoves && lastKidMoveDone) return opp }
        }
        return null
    }
    /** Material check used for "survive": not more than 3 points down. */
    fun decisiveAgainst(g: Game, kid: Int): Boolean {
        var bal = 0
        for (s in 0 until 64) { val p = g.position.at(s); if (p != 0) bal += P.VALUE[P.type(p)] * if (P.color(p) == kid) 1 else -1 }
        return bal < -300
    }
}

@Composable
fun ChallengesScreen(state: AppState, header: @Composable () -> Unit = { ScreenTitle("🏰", "Challenges") }) {
    var playing by remember { mutableStateOf<Challenge?>(null) }
    @Suppress("UNUSED_VARIABLE") val v = state.version
    playing?.let { c -> ChallengePlay(state, c) { playing = null }; return }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
        header()
        LazyVerticalGrid(GridCells.Adaptive(340.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.content.challenges) { c ->
                val open = ChallengeRules.unlocked(state, c)
                val stars = state.progress.challengeStars[c.id] ?: 0
                val accent = TabColors.PLAY.color
                val need = state.content.lesson(c.unlock)?.title ?: ""
                val tap: () -> Unit = { if (open) { state.tryStart(com.example.data.TimeGate.Kind.GAME) { playing = c } } else { state.showToast(if (need.isBlank()) "Not open yet. Keep going on your map!" else "Finish the lesson \"$need\" to open this challenge."); state.say("Finish the lesson $need to open this challenge!") } }
                Row(Modifier.fillMaxWidth().softShadow(if (open) 8.dp else 3.dp).clip(Kid.radius).background(if (open) Kid.card else Kid.card2).pressable(onClick = tap)
                    .semantics(mergeDescendants = true) { role = Role.Button }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(70.dp)) {
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(if (open) TabColors.PLAY.tintColor else Kid.locked)) {
                            val pos = remember(c.id) { runCatching { com.example.chess.Position.fromFen(c.fen) }.getOrNull() }
                            if (pos != null) ChessBoard(pos, Modifier.fillMaxSize().alpha(if (open) 1f else 0.45f), interactive = false, animate = false)
                            else KIcon(KidIcons.cCastle, TabColors.PLAY.color, 32.dp)
                        }
                        if (!open) Box(Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp).size(30.dp).background(Kid.ink, CircleShape), contentAlignment = Alignment.Center) {
                            KIcon(KidIcons.lock, Color.White, 17.dp)
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(c.title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 25.sp, color = if (open) Kid.ink else Kid.soft, maxLines = 2)
                        if (open) StarRow(stars, size = 22) else Text(if (need.isBlank()) "Not open yet" else "Finish: $need", fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Kid.ink, maxLines = 2)
                    }
                    Spacer(Modifier.width(10.dp))
                    if (open) Box(Modifier.size(58.dp).background(accent, CircleShape), contentAlignment = Alignment.Center) { KIcon(KidIcons.playArrow, Color.White, 32.dp) }
                    else Box(Modifier.size(52.dp).background(TabColors.PLAY.tintColor, CircleShape), contentAlignment = Alignment.Center) { KIcon(KidIcons.volumeUp, accent, 26.dp) }
                }
            }
        }
    }
}

@Composable
private fun ChallengePlay(state: AppState, c: Challenge, onExit: () -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }
    var decisive by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) { state.say(c.say) }
    result?.let { (won, moves) ->
        val stars = if (won) ChallengeRules.stars(c, moves) else 0
        LaunchedEffect(Unit) {
            state.say(if (won) (if (c.goal == "win" && decisive) Phrases.botGivesUp else Phrases.challengeWin) else Phrases.challengeFail)
            if (won) state.update { p -> p.challengeStars[c.id] = maxOf(p.challengeStars[c.id] ?: 0, stars) }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(if (won) "🏆" else "💪", fontSize = 110.sp)
                Text(if (won) "Challenge complete!" else "So close!", style = MaterialTheme.typography.displaySmall)
                if (won) { StarRow(stars, size = 56); Text("You used $moves moves", style = MaterialTheme.typography.titleLarge) }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    BigButton("Try again", emoji = "🔁", color = Kid.orange) { state.tryStart(com.example.data.TimeGate.Kind.GAME) { result = null; decisive = false; attempt++ } }   // a new attempt is a new game (Q-10)
                    BigButton("All challenges", emoji = "🏰", color = Kid.green, onClick = onExit)
                }
            }
        }
        Confetti(if (won) 1 else 0)
        return
    }
    key(attempt) {
        BotMatch(state, rung = null, kidColor = c.kidColor, clockSeconds = null, startFen = c.fen, allowReview = false, saveSlot = false,
            header = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${c.emoji} ${c.title}", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    SoftButton("Leave", icon = KidIcons.home, onClick = onExit)
                }
                CoachBubble(c.say, state)
            },
            mover = { g ->
                if (c.goal == "win" && g.position.turn != c.kidColor) {
                    // The bot resigns when it is hopelessly lost (checked from the bot's side).
                    val line = state.engines.analyse(g.position, 1, 10).firstOrNull()
                    if (line != null && line.score <= -1000) { decisive = true; null } else state.engines.strongMove(g, 300)
                } else state.engines.strongMove(g, 300)
            },
            judge = { g, k -> ChallengeRules.judge(c, g, k, decisive) },
            status = { _, k -> Text("Moves: $k / ${c.maxMoves}   ⭐⭐⭐ in ${c.par}", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
            onEnd = { w, g -> result = (w == c.kidColor) to ((g.ply + (if (c.kidColor == g.startPosition.turn) 1 else 0)) / 2) })
    }
}
