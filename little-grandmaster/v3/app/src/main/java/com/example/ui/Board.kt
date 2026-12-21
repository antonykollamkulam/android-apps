package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.example.R
import com.example.chess.Move
import com.example.chess.P
import com.example.chess.Position
import com.example.chess.Sq
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

object BoardColors {
    data class Palette(val name: String, val light: Color, val dark: Color)
    val palettes = listOf(
        Palette("Classic", Color(0xFFF0D9B5), Color(0xFFB58863)),
        Palette("Meadow", Color(0xFFE7F3EA), Color(0xFF1F6B45)),
        Palette("High contrast", Color(0xFFFFF8E7), Color(0xFF8FA3C8)),   // G-37: a mid blue-grey, so black pieces stand out on the dark squares
    )
    var themeIndex by androidx.compose.runtime.mutableIntStateOf(0)
    /** Tests switch this on to read the per-square labels without a screen reader. */
    var forceSquareSemantics = false
    private fun palette() = palettes[themeIndex.coerceIn(0, palettes.lastIndex)]
    /** Pieces stay the same set. Only the square colours change. */
    val light: Color get() = palette().light
    val dark: Color get() = palette().dark
    val lastMove = Color(0x66F7D44A)
    val selected = Color(0x8858C46B)
    val dot = Color(0x5525613A)
    val hint = Color(0xAAFFD54F)
    val check = Color(0xFFFF8A65)
    val danger = Color(0xFFFFA726)
    val arrow = Color(0xCC2E7D32)
    val arrowCoach = Color(0xCCF08A24)
    val tapGood = Color(0xAA66BB6A)
}

data class BoardArrow(val from: Int, val to: Int, val color: Color = BoardColors.arrow)

@Composable
private fun pieceImages(): Map<Int, ImageBitmap> {
    val ids = mapOf(
        P.PAWN to (R.drawable.piece_wp to R.drawable.piece_bp), P.KNIGHT to (R.drawable.piece_wn to R.drawable.piece_bn),
        P.BISHOP to (R.drawable.piece_wb to R.drawable.piece_bb), P.ROOK to (R.drawable.piece_wr to R.drawable.piece_br),
        P.QUEEN to (R.drawable.piece_wq to R.drawable.piece_bq), P.KING to (R.drawable.piece_wk to R.drawable.piece_bk))
    val out = HashMap<Int, ImageBitmap>()
    for ((t, pair) in ids) { out[P.make(t, 0)] = ImageBitmap.imageResource(pair.first); out[P.make(t, 1)] = ImageBitmap.imageResource(pair.second) }
    return out
}

/** Counts the real boards currently on screen. */
object BoardGuard { var boards by androidx.compose.runtime.mutableIntStateOf(0) }

/**
 * The kid-friendly board. Tap a piece then a square, or drag it. Legal squares show big dots,
 * the last move is tinted, a king in check glows, and promotion opens a picker with the queen first.
 *
 * [movable] decides which pieces the child may pick up; [moves] returns candidate moves for a square
 * (normally the legal moves; in free "stars" mode the hero's pseudo-moves).
 */
@Composable
fun ChessBoard(
    position: Position,
    modifier: Modifier = Modifier,
    flipped: Boolean = false,
    lastMove: Move? = null,
    interactive: Boolean = true,
    movable: (Int) -> Boolean = { s -> val p = position.at(s); p != 0 && P.color(p) == position.turn },
    moves: (Int) -> List<Move> = { s -> position.legalMoves(s) },
    onMove: (Move) -> Unit = {},
    onSquareTap: ((Int) -> Unit)? = null,
    /** Called when a piece is selected and the tap lands on a square it cannot go to (lets a screen explain instead of staying silent). */
    onBlockedTap: ((Int) -> Unit)? = null,
    highlights: Set<Int> = emptySet(),
    goodMarks: Set<Int> = emptySet(),
    stars: Set<Int> = emptySet(),
    arrows: List<BoardArrow> = emptyList(),
    danger: Set<Int> = emptySet(),
    showCoordinates: Boolean = false,
    showCheck: Boolean = true,
    animate: Boolean = true,
) {
    // QA UI-G: every real board on screen (lesson, puzzle, review, Detective, brain game ...) holds the trophy toast back; thumbnails (animate = false) do not
    if (animate) DisposableEffect(Unit) { BoardGuard.boards++; onDispose { BoardGuard.boards-- } }
    val images = pieceImages()
    var selected by remember(position) { mutableIntStateOf(-1) }
    var dragFrom by remember(position) { mutableIntStateOf(-1) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var promoChoices by remember(position) { mutableStateOf<List<Move>>(emptyList()) }
    val anim = remember { Animatable(1f) }
    val animMove = lastMove
    val reduce = LocalReduceMotion.current
    LaunchedEffect(position, animMove) {
        if (animate && !reduce && animMove != null) { anim.snapTo(0f); anim.animateTo(1f, tween(220)) } else anim.snapTo(1f)
    }
    val pulseAnim = rememberInfiniteTransition(label = "pulse").animateFloat(0.35f, 0.9f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p")
    val pulse = if (reduce) 0.55f else pulseAnim.value
    val movesNow by rememberUpdatedState(moves)
    val movableNow by rememberUpdatedState(movable)
    val onMoveNow by rememberUpdatedState(onMove)
    val currentMoves = remember(position, selected) { if (selected >= 0) moves(selected) else emptyList() }
    val dragMoves = remember(position, dragFrom) { if (dragFrom >= 0) moves(dragFrom) else emptyList() }

    fun tryMove(from: Int, to: Int, cands: List<Move>) {
        val ms = cands.filter { it.from == from && it.to == to }
        when {
            ms.isEmpty() -> {}
            ms.size == 1 -> onMoveNow(ms[0])
            else -> promoChoices = ms.sortedBy { listOf(P.QUEEN, P.KNIGHT, P.ROOK, P.BISHOP).indexOf(it.promo) }
        }
    }

    BoxWithConstraints(modifier.aspectRatio(1f)) {
        val sizePx = with(LocalDensity.current) { min(maxWidth.toPx(), maxHeight.toPx()) }
        val sq = sizePx / 8f
        fun squareAt(o: Offset): Int {
            val c = (o.x / sq).toInt(); val r = (o.y / sq).toInt()
            if (c !in 0..7 || r !in 0..7) return -1
            return if (flipped) Sq.of(7 - c, r) else Sq.of(c, 7 - r)
        }
        fun topLeft(s: Int): Offset { val f = Sq.file(s); val r = Sq.rank(s); return if (flipped) Offset((7 - f) * sq, r * sq) else Offset(f * sq, (7 - r) * sq) }
        // One path for a tap, used by touch and by a screen reader's "activate".
        // NEW-01: read the live selection and move list (the old code used a list captured when the gesture started, which was always empty).
        fun tapSquare(s1: Int) {
            when {
                s1 < 0 -> selected = -1
                selected >= 0 && movesNow(selected).any { it.to == s1 } -> { val from = selected; selected = -1; tryMove(from, s1, movesNow(from)) }
                movableNow(s1) -> selected = if (selected == s1) -1 else s1
                else -> { if (selected >= 0) onBlockedTap?.invoke(s1); selected = -1 }
            }
        }
        val squareLight = BoardColors.light
        val squareDark = BoardColors.dark

        Canvas(
            Modifier.fillMaxSize().shadow(6.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp))
                .pointerInput(position, interactive, onSquareTap, flipped) {
                    if (!interactive) return@pointerInput
                    awaitEachGesture {
                      try {
                        val down = awaitFirstDown()
                        val s0 = squareAt(down.position)
                        if (onSquareTap != null) {
                            if (s0 >= 0) { down.consume(); onSquareTap(s0) }
                            return@awaitEachGesture
                        }
                        if (promoChoices.isNotEmpty()) return@awaitEachGesture
                        var dragging = false
                        val canDrag = s0 >= 0 && movableNow(s0)
                        if (canDrag) { dragFrom = s0; dragPos = down.position }
                        var up = down.position
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break   // a second finger is ignored (G-35)
                            up = ch.position
                            if (canDrag) {
                                if (!dragging && hypot(up.x - down.position.x, up.y - down.position.y) > sq * 0.25f) dragging = true
                                if (dragging) { dragPos = up; ch.consume() }
                            }
                            if (!ch.pressed) break
                        }
                        val s1 = squareAt(up)
                        if (dragging) {
                            val from = dragFrom; dragFrom = -1
                            if (s1 >= 0 && s1 != from) { selected = -1; tryMove(from, s1, movesNow(from)) } else selected = from
                        } else {
                            dragFrom = -1
                            tapSquare(s1)
                        }
                      } finally { dragFrom = -1 }   // a gesture that is cancelled half-way (the board turns non-interactive) never leaves a piece "held"
                    }
                }
        ) {
            val cell = Size(sq, sq)
            for (s in 0 until 64) {
                val tl = topLeft(s)
                drawRect(if (Sq.isLight(s)) squareLight else squareDark, tl, cell)
            }
            lastMove?.let { m -> drawRect(BoardColors.lastMove, topLeft(m.from), cell); drawRect(BoardColors.lastMove, topLeft(m.to), cell) }
            for (h in highlights) drawRect(BoardColors.hint.copy(alpha = pulse), topLeft(h), cell)
            for (g in goodMarks) drawRect(BoardColors.tapGood, topLeft(g), cell)
            if (selected >= 0) drawRect(BoardColors.selected, topLeft(selected), cell)
            if (dragFrom >= 0) drawRect(BoardColors.selected, topLeft(dragFrom), cell)
            // check glow
            if (showCheck && position.kingSquare(position.turn) >= 0 && position.inCheck()) {
                val k = position.kingSquare(position.turn); val c = topLeft(k) + Offset(sq / 2, sq / 2)
                drawCircle(Brush.radialGradient(listOf(BoardColors.check, Color.Transparent), c, sq * 0.75f), sq * 0.75f, c)
            }
            for (d in danger) { val c = topLeft(d) + Offset(sq / 2, sq / 2); drawCircle(BoardColors.danger.copy(alpha = pulse * 0.8f), sq * 0.48f, c, style = Stroke(sq * 0.08f)) }
            if (showCoordinates) drawCoords(sq, flipped, squareLight, squareDark)
            // stars
            for (s in stars) if (position.at(s) == 0) drawStar(topLeft(s) + Offset(sq / 2, sq / 2), sq * 0.36f)
            // pieces
            val moving = if (anim.value < 1f) lastMove else null
            for (s in 0 until 64) {
                val p = position.at(s); if (p == 0) continue
                if (s == dragFrom) continue // drawn last, following the finger
                var tl = topLeft(s)
                if (moving != null && s == moving.to) { val a = topLeft(moving.from); tl = a + (tl - a) * anim.value }
                images[p]?.let { drawPiece(it, tl, sq) }
            }
            // castling rook animation is instant; fine for kids.
            // dots
            val dots = if (dragFrom >= 0) dragMoves else currentMoves
            for (m in dots.distinctBy { it.to }) {
                val c = topLeft(m.to) + Offset(sq / 2, sq / 2)
                if (position.at(m.to) != 0) drawCircle(BoardColors.dot, sq * 0.46f, c, style = Stroke(sq * 0.09f))
                else drawCircle(BoardColors.dot, sq * 0.17f, c)
            }
            for (a in arrows) drawArrow(topLeft(a.from) + Offset(sq / 2, sq / 2), topLeft(a.to) + Offset(sq / 2, sq / 2), sq, a.color)
            if (dragFrom >= 0) {
                val p = position.at(dragFrom)
                images[p]?.let { drawPiece(it, dragPos - Offset(sq * 0.6f, sq * 0.9f), sq * 1.2f) }
            }
        }
        // Screen-reader support (G-36): every square is a labelled node, e.g. "e4, white pawn", "g1, empty, legal move".
        val am = androidx.compose.ui.platform.LocalContext.current.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager
        if (interactive && (BoardColors.forceSquareSemantics || am?.isEnabled == true)) {   // only boards you can play on get 64 nodes; thumbnails stay one picture
            val cellDp = with(LocalDensity.current) { sq.toDp() }
            val legalTo = (if (dragFrom >= 0) dragMoves else currentMoves).map { it.to }.toSet()
            for (s in 0 until 64) {
                val tl = topLeft(s)
                Box(Modifier.offset { IntOffset(tl.x.toInt(), tl.y.toInt()) }.size(cellDp).semantics {
                    contentDescription = BoardLabels.square(position, s, selected = s == selected, legal = s in legalTo, star = s in stars)
                    role = Role.Button
                    if (interactive) onClick { if (onSquareTap != null) onSquareTap(s) else tapSquare(s); true }
                })
            }
        }
        if (promoChoices.isNotEmpty()) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable { /* a stray tap must not drop the choice (G-35); use Cancel */ }, contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxWidth(0.92f).widthIn(max = 420.dp).background(Kid.card, RoundedCornerShape(20.dp)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Pick a new piece!", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Kid.ink)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (m in promoChoices) {
                            val img = images[P.make(m.promo, position.turn)]!!
                            Box(Modifier.weight(1f).widthIn(max = 84.dp).aspectRatio(1f).border(3.dp, if (m.promo == P.QUEEN) Color(0xFFFFB300) else Color(0xFFDDDDDD), RoundedCornerShape(16.dp))
                                .clickable { promoChoices = emptyList(); onMove(m) }, contentAlignment = Alignment.Center) {
                                Canvas(Modifier.fillMaxSize().padding(6.dp)) { drawImage(img, dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("✖ Cancel", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Kid.soft, modifier = Modifier.clickable { promoChoices = emptyList() }.padding(horizontal = 16.dp, vertical = 10.dp))
                }
            }
        }
    }
}

private fun DrawScope.drawPiece(img: ImageBitmap, tl: Offset, size: Float) {
    drawImage(img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height),
        dstOffset = IntOffset(tl.x.toInt(), tl.y.toInt()), dstSize = IntSize(size.toInt(), size.toInt()), filterQuality = FilterQuality.Medium)
}

private fun DrawScope.drawStar(c: Offset, r: Float) {
    val path = Path()
    for (i in 0 until 10) {
        val ang = -PI / 2 + i * PI / 5; val rad = if (i % 2 == 0) r else r * 0.45f
        val x = c.x + (rad * cos(ang)).toFloat(); val y = c.y + (rad * sin(ang)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, Color(0xFFFFC107)); drawPath(path, Color(0xFFE65100), style = Stroke(r * 0.1f))
}

private fun DrawScope.drawArrow(a: Offset, b: Offset, sq: Float, color: Color) {
    val ang = atan2(b.y - a.y, b.x - a.x)
    val head = sq * 0.42f
    val end = Offset(b.x - cos(ang) * head * 0.8f, b.y - sin(ang) * head * 0.8f)
    drawLine(color, a, end, strokeWidth = sq * 0.18f, cap = StrokeCap.Round)
    val p = Path().apply {
        moveTo(b.x, b.y)
        lineTo(b.x - cos(ang - 0.5f) * head, b.y - sin(ang - 0.5f) * head)
        lineTo(b.x - cos(ang + 0.5f) * head, b.y - sin(ang + 0.5f) * head)
        close()
    }
    drawPath(p, color)
}

private fun DrawScope.drawCoords(sq: Float, flipped: Boolean, light: Color, dark: Color) {
    val paint = android.graphics.Paint().apply { isAntiAlias = true; textSize = sq * 0.2f; isFakeBoldText = true }
    // A label takes the colour of the OTHER kind of square, so it is readable on whatever square it sits on (A-08).
    fun on(file: Int, rank: Int): Int = (if (Sq.isLight(Sq.of(file, rank))) dark else light).copy(alpha = 1f).toArgb()
    drawContext.canvas.nativeCanvas.apply {
        val bottomRank = if (flipped) 7 else 0; val leftFile = if (flipped) 7 else 0
        for (i in 0 until 8) {
            val file = if (flipped) 7 - i else i; val rank = if (flipped) i else 7 - i
            paint.color = on(file, bottomRank)
            drawText(('a' + file).toString(), i * sq + sq * 0.80f, 8 * sq - sq * 0.06f, paint)
            paint.color = on(leftFile, rank)
            drawText(('1' + rank).toString(), sq * 0.05f, i * sq + sq * 0.24f, paint)
        }
    }
}

/** Spoken names for squares (TalkBack). Pure, so tests can check them. */
object BoardLabels {
    private val names = mapOf(P.PAWN to "pawn", P.KNIGHT to "knight", P.BISHOP to "bishop", P.ROOK to "rook", P.QUEEN to "queen", P.KING to "king")
    fun square(pos: Position, s: Int, selected: Boolean = false, legal: Boolean = false, star: Boolean = false): String {
        val p = pos.at(s)
        val what = if (p == 0) "empty" else "${if (P.color(p) == 0) "white" else "black"} ${names[P.type(p)] ?: "piece"}"
        return buildString {
            append(Sq.name(s)).append(", ").append(what)
            if (selected) append(", selected")
            if (legal) append(", you can move here")
            if (star && p == 0) append(", star")
        }
    }
}

/** Squares holding pieces of [color] that the other side attacks and nobody defends (for the danger glow). */
fun hangingSquares(pos: Position, color: Int): Set<Int> {
    val out = HashSet<Int>()
    for (s in 0 until 64) {
        val p = pos.at(s)
        if (p == 0 || P.color(p) != color || P.type(p) == P.KING) continue
        if (pos.isAttacked(s, 1 - color) && !pos.isAttacked(s, color)) out += s
    }
    return out
}
