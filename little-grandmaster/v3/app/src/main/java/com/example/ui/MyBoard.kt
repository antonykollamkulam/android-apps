package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Totals

/** "My board": one square per lesson (8 x 8 per page). Shown at the top of Learn (owner decision); Home keeps the slim progress bar. */
/** One square per lesson, in pages of 64, so lesson 65 and beyond stay visible. */
internal const val BOARD_PAGE = 64

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
internal fun MyBoard(state: AppState, compact: Boolean = false, modifier: Modifier = Modifier.fillMaxWidth(), cellSize: Dp? = null) {
    val p = state.progress
    val lessons = Totals.lessons(state.content)
    val doneN = Totals.lessonsDone(state.content, state.course, p)
    val next = lessons.firstOrNull { !state.course.lessonDone(p, it) && state.course.lessonUnlocked(p, it) }
    val pages = ((lessons.size + BOARD_PAGE - 1) / BOARD_PAGE).coerceAtLeast(1)
    val nextPage = if (next == null) 0 else (lessons.indexOf(next) / BOARD_PAGE).coerceIn(0, pages - 1)
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(nextPage) }
    if (page > pages - 1) page = pages - 1
    val cell = cellSize ?: if (compact) 28.dp else 32.dp
    val slice = lessons.drop(page * BOARD_PAGE).take(BOARD_PAGE)
    val rows = ((slice.size + 7) / 8).coerceAtLeast(1)
    KidCard(modifier.testTag("myBoard")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KIcon(KidIcons.cBoard, Kid.meadow, 28.dp); Spacer(Modifier.width(10.dp))
            Text("My board", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 25.sp, color = Kid.ink, modifier = Modifier.weight(1f))
            val count = "$doneN of ${lessons.size}"
            Text(count, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.ink,
                modifier = Modifier.pressable { state.sayRequested("$count lessons") })
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.align(Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in rows - 1 downTo 0) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in 0 until 8) {
                    val i = r * 8 + c
                    val l = slice.getOrNull(i)
                    val stars = l?.let { p.lessonStars[it.id] } ?: 0
                    val done = l != null && state.course.lessonDone(p, l)
                    val bg = when { l == null -> Color.Transparent; stars >= 3 -> Kid.gold; done -> Kid.meadow; (r + c) % 2 == 0 -> Kid.skyTint; else -> Kid.card2 }
                    Box(Modifier.size(cell).background(bg, RoundedCornerShape(6.dp))
                        .then(if (l != null && l == next) Modifier.border(2.dp, Kid.meadow, RoundedCornerShape(6.dp)) else Modifier), contentAlignment = Alignment.Center) {
                        if (done) KIcon(if (stars >= 3) KidIcons.cStar else KidIcons.check, if (stars >= 3) Kid.onGold else Color.White, if (compact) 14.dp else 16.dp)
                    }
                }
            }
        }
        if (pages > 1) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("Board ${page + 1} of $pages", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Kid.ink)
                Spacer(Modifier.width(12.dp))
                if (page > 0) SoftButton("Back a board") { page-- }
                if (page < pages - 1) SoftButton("More lessons") { page++ }
            }
        }
        Spacer(Modifier.height(10.dp))
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((col, label) in listOf(Kid.gold to "3 stars", Kid.meadow to "Done")) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                    Box(Modifier.size(16.dp).background(col, RoundedCornerShape(4.dp))); Spacer(Modifier.width(5.dp))
                    Text(label, fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Kid.ink, maxLines = 1)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                Box(Modifier.size(16.dp).border(2.dp, Kid.meadow, RoundedCornerShape(4.dp))); Spacer(Modifier.width(5.dp))
                Text("Up next", fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Kid.ink, maxLines = 1)
            }
        }
    }
}


/** A small 8 x 8 of the same board for the Home card (N-05): same colours as [MyBoard], no words, drawn at [cell] size on the page of the next lesson. */
@Composable
internal fun MiniBoard(state: AppState, cell: Dp, modifier: Modifier = Modifier) {
    val p = state.progress
    val lessons = Totals.lessons(state.content)
    val next = lessons.firstOrNull { !state.course.lessonDone(p, it) && state.course.lessonUnlocked(p, it) }
    val pages = ((lessons.size + BOARD_PAGE - 1) / BOARD_PAGE).coerceAtLeast(1)
    val page = if (next == null) 0 else (lessons.indexOf(next) / BOARD_PAGE).coerceIn(0, pages - 1)
    val slice = lessons.drop(page * BOARD_PAGE).take(BOARD_PAGE)
    val rows = ((slice.size + 7) / 8).coerceAtLeast(1)
    Column(modifier.testTag("miniBoard"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (r in rows - 1 downTo 0) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (c in 0 until 8) {
                val l = slice.getOrNull(r * 8 + c)
                val stars = l?.let { p.lessonStars[it.id] } ?: 0
                val done = l != null && state.course.lessonDone(p, l)
                val bg = when { l == null -> Color.Transparent; stars >= 3 -> Kid.gold; done -> Kid.meadow; (r + c) % 2 == 0 -> Kid.skyTint; else -> Kid.card2 }
                Box(Modifier.size(cell).background(bg, RoundedCornerShape(3.dp)).then(if (l != null && l == next) Modifier.border(2.dp, Kid.meadow, RoundedCornerShape(3.dp)) else Modifier))
            }
        }
    }
}

/** The slim version of "My board" above the Learn path on a phone (N-04): progress, and one tap opens the 8 x 8. The whole card is the button. */
@Composable
internal fun MyBoardStrip(state: AppState, onOpen: () -> Unit) {
    val lessons = Totals.lessons(state.content)
    val doneN = Totals.lessonsDone(state.content, state.course, state.progress)
    KidCard(Modifier.testTag("myBoardStrip").semantics(mergeDescendants = true) { contentDescription = "My board, $doneN of ${lessons.size} lessons. See my board" }, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KIcon(KidIcons.cBoard, Kid.meadow, 28.dp); Spacer(Modifier.width(10.dp))
            Text("My board", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = Kid.ink, modifier = Modifier.weight(1f), maxLines = 1)
            Text("$doneN of ${lessons.size}", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.ink, maxLines = 1)
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(12.dp).background(Kid.line, RoundedCornerShape(50))) { Box(Modifier.fillMaxWidth(doneN / lessons.size.coerceAtLeast(1).toFloat()).fillMaxHeight().background(Kid.meadow, RoundedCornerShape(50))) }
        Spacer(Modifier.height(8.dp))
        Text("See my board  ›", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.sky, modifier = Modifier.heightIn(min = 32.dp))
    }
}
