package com.example.chess

/**
 * Compact, rules-complete chess core.
 * Squares: 0 = a1 … 7 = h1, 56 = a8 … 63 = h8.
 * Pieces: 0 empty; white = type (1..6), black = type | 8.
 */
object P {
    const val EMPTY = 0
    const val PAWN = 1; const val KNIGHT = 2; const val BISHOP = 3; const val ROOK = 4; const val QUEEN = 5; const val KING = 6
    const val BLACK = 8
    fun type(p: Int) = p and 7
    fun isWhite(p: Int) = p != 0 && p and 8 == 0
    fun isBlack(p: Int) = p and 8 != 0
    fun color(p: Int) = if (p and 8 != 0) 1 else 0
    fun make(type: Int, color: Int) = if (color == 0) type else type or 8
    val VALUE = intArrayOf(0, 100, 320, 330, 500, 900, 0)
    fun letter(type: Int) = " PNBRQK"[type]
    fun fromLetter(c: Char): Int {
        val t = "PNBRQK".indexOf(c.uppercaseChar()) + 1
        require(t > 0) { "bad piece $c" }
        return if (c.isUpperCase()) t else t or 8
    }
    fun name(type: Int) = when (type) { PAWN -> "pawn"; KNIGHT -> "knight"; BISHOP -> "bishop"; ROOK -> "rook"; QUEEN -> "queen"; KING -> "king"; else -> "piece" }
}

object Sq {
    fun file(s: Int) = s and 7
    fun rank(s: Int) = s shr 3
    fun of(file: Int, rank: Int) = rank * 8 + file
    fun name(s: Int) = "${'a' + file(s)}${'1' + rank(s)}"
    fun parse(n: String): Int {
        require(n.length == 2 && n[0] in 'a'..'h' && n[1] in '1'..'8') { "bad square $n" }
        return of(n[0] - 'a', n[1] - '1')
    }
    fun isLight(s: Int) = (file(s) + rank(s)) % 2 == 1
}

data class Move(val from: Int, val to: Int, val promo: Int = 0) {
    fun uci() = Sq.name(from) + Sq.name(to) + (if (promo != 0) P.letter(promo).lowercaseChar().toString() else "")
    companion object {
        fun parseUci(s: String): Move {
            require(s.length == 4 || s.length == 5) { "bad uci $s" }
            val promo = if (s.length == 5) P.type(P.fromLetter(s[4].lowercaseChar())) else 0
            return Move(Sq.parse(s.substring(0, 2)), Sq.parse(s.substring(2, 4)), promo)
        }
    }
}

class Position(
    val board: IntArray,
    val turn: Int,          // 0 white, 1 black
    val castling: Int,      // 1 K, 2 Q, 4 k, 8 q
    val ep: Int,            // en-passant target square or -1
    val halfmove: Int,
    val fullmove: Int,
) {
    fun at(s: Int) = board[s]
    fun kingSquare(color: Int): Int { val k = P.make(P.KING, color); for (i in 0 until 64) if (board[i] == k) return i; return -1 }

    fun isAttacked(s: Int, by: Int): Boolean {
        val f = Sq.file(s); val r = Sq.rank(s)
        // pawns
        val pr = if (by == 0) r - 1 else r + 1
        if (pr in 0..7) for (df in intArrayOf(-1, 1)) { val pf = f + df; if (pf in 0..7 && board[Sq.of(pf, pr)] == P.make(P.PAWN, by)) return true }
        for ((df, dr) in KNIGHT_D) { val nf = f + df; val nr = r + dr; if (nf in 0..7 && nr in 0..7 && board[Sq.of(nf, nr)] == P.make(P.KNIGHT, by)) return true }
        for ((df, dr) in KING_D) { val nf = f + df; val nr = r + dr; if (nf in 0..7 && nr in 0..7 && board[Sq.of(nf, nr)] == P.make(P.KING, by)) return true }
        for ((df, dr) in ROOK_D) if (slideHits(f, r, df, dr, by, P.ROOK)) return true
        for ((df, dr) in BISHOP_D) if (slideHits(f, r, df, dr, by, P.BISHOP)) return true
        return false
    }
    private fun slideHits(f: Int, r: Int, df: Int, dr: Int, by: Int, kind: Int): Boolean {
        var nf = f + df; var nr = r + dr
        while (nf in 0..7 && nr in 0..7) {
            val p = board[Sq.of(nf, nr)]
            if (p != 0) return P.color(p) == by && (P.type(p) == kind || P.type(p) == P.QUEEN)
            nf += df; nr += dr
        }
        return false
    }
    fun inCheck(color: Int = turn): Boolean { val k = kingSquare(color); return k >= 0 && isAttacked(k, 1 - color) }

    /** Pseudo-legal moves (may leave own king in check). */
    fun pseudoMoves(out: MutableList<Move> = ArrayList(48), onlyFrom: Int = -1): MutableList<Move> {
        for (s in 0 until 64) {
            if (onlyFrom >= 0 && s != onlyFrom) continue
            val p = board[s]; if (p == 0 || P.color(p) != turn) continue
            val f = Sq.file(s); val r = Sq.rank(s)
            when (P.type(p)) {
                P.PAWN -> {
                    val dir = if (turn == 0) 1 else -1; val start = if (turn == 0) 1 else 6; val last = if (turn == 0) 7 else 0
                    val r1 = r + dir
                    if (r1 in 0..7) {
                        val one = Sq.of(f, r1)
                        if (board[one] == 0) {
                            addPawn(out, s, one, r1 == last)
                            if (r == start) { val two = Sq.of(f, r + 2 * dir); if (board[two] == 0) out.add(Move(s, two)) }
                        }
                        for (df in intArrayOf(-1, 1)) {
                            val nf = f + df; if (nf !in 0..7) continue
                            val t = Sq.of(nf, r1); val q = board[t]
                            if ((q != 0 && P.color(q) != turn) || t == ep) addPawn(out, s, t, r1 == last)
                        }
                    }
                }
                P.KNIGHT -> steps(out, s, f, r, KNIGHT_D)
                P.KING -> {
                    steps(out, s, f, r, KING_D)
                    castleMoves(out, s)
                }
                P.BISHOP -> slides(out, s, f, r, BISHOP_D)
                P.ROOK -> slides(out, s, f, r, ROOK_D)
                P.QUEEN -> { slides(out, s, f, r, BISHOP_D); slides(out, s, f, r, ROOK_D) }
            }
        }
        return out
    }
    private fun addPawn(out: MutableList<Move>, from: Int, to: Int, promo: Boolean) {
        if (promo) for (t in intArrayOf(P.QUEEN, P.ROOK, P.BISHOP, P.KNIGHT)) out.add(Move(from, to, t)) else out.add(Move(from, to))
    }
    private fun steps(out: MutableList<Move>, s: Int, f: Int, r: Int, d: Array<IntArray>) {
        for ((df, dr) in d) { val nf = f + df; val nr = r + dr; if (nf in 0..7 && nr in 0..7) { val t = Sq.of(nf, nr); val q = board[t]; if (q == 0 || P.color(q) != turn) out.add(Move(s, t)) } }
    }
    private fun slides(out: MutableList<Move>, s: Int, f: Int, r: Int, d: Array<IntArray>) {
        for ((df, dr) in d) {
            var nf = f + df; var nr = r + dr
            while (nf in 0..7 && nr in 0..7) {
                val t = Sq.of(nf, nr); val q = board[t]
                if (q == 0) out.add(Move(s, t)) else { if (P.color(q) != turn) out.add(Move(s, t)); break }
                nf += df; nr += dr
            }
        }
    }
    private fun castleMoves(out: MutableList<Move>, s: Int) {
        val opp = 1 - turn
        if (turn == 0 && s == 4) {
            if (castling and 1 != 0 && board[5] == 0 && board[6] == 0 && board[7] == P.ROOK && !isAttacked(4, opp) && !isAttacked(5, opp) && !isAttacked(6, opp)) out.add(Move(4, 6))
            if (castling and 2 != 0 && board[3] == 0 && board[2] == 0 && board[1] == 0 && board[0] == P.ROOK && !isAttacked(4, opp) && !isAttacked(3, opp) && !isAttacked(2, opp)) out.add(Move(4, 2))
        } else if (turn == 1 && s == 60) {
            val r = P.make(P.ROOK, 1)
            if (castling and 4 != 0 && board[61] == 0 && board[62] == 0 && board[63] == r && !isAttacked(60, opp) && !isAttacked(61, opp) && !isAttacked(62, opp)) out.add(Move(60, 62))
            if (castling and 8 != 0 && board[59] == 0 && board[58] == 0 && board[57] == 0 && board[56] == r && !isAttacked(60, opp) && !isAttacked(59, opp) && !isAttacked(58, opp)) out.add(Move(60, 58))
        }
    }

    fun isCastle(m: Move) = P.type(board[m.from]) == P.KING && kotlin.math.abs(m.to - m.from) == 2
    fun isEnPassant(m: Move) = P.type(board[m.from]) == P.PAWN && m.to == ep && board[m.to] == 0 && Sq.file(m.from) != Sq.file(m.to)
    fun isCapture(m: Move) = board[m.to] != 0 || isEnPassant(m)
    fun capturedPiece(m: Move) = if (isEnPassant(m)) P.make(P.PAWN, 1 - turn) else board[m.to]

    /** Applies a (pseudo-legal) move and returns the new position. */
    fun play(m: Move): Position {
        val b = board.copyOf()
        val p = b[m.from]; val type = P.type(p)
        var newEp = -1
        var hm = halfmove + 1
        if (type == P.PAWN || b[m.to] != 0) hm = 0
        if (type == P.PAWN && m.to == ep && b[m.to] == 0 && Sq.file(m.from) != Sq.file(m.to)) {
            b[m.to + if (turn == 0) -8 else 8] = 0
        }
        if (type == P.PAWN && kotlin.math.abs(m.to - m.from) == 16) newEp = (m.from + m.to) / 2
        b[m.to] = if (m.promo != 0) P.make(m.promo, turn) else p
        b[m.from] = 0
        if (type == P.KING && kotlin.math.abs(m.to - m.from) == 2) {
            when (m.to) { 6 -> { b[5] = b[7]; b[7] = 0 }; 2 -> { b[3] = b[0]; b[0] = 0 }; 62 -> { b[61] = b[63]; b[63] = 0 }; 58 -> { b[59] = b[56]; b[56] = 0 } }
        }
        var c = castling
        for (sq in intArrayOf(m.from, m.to)) when (sq) { 4 -> c = c and 3.inv(); 60 -> c = c and 12.inv(); 7 -> c = c and 1.inv(); 0 -> c = c and 2.inv(); 63 -> c = c and 4.inv(); 56 -> c = c and 8.inv() }
        // Only keep the ep square if an en-passant capture is actually possible (FEN/repetition convention).
        val fm = if (turn == 1) fullmove + 1 else fullmove
        if (newEp >= 0) {
            val capR = Sq.rank(m.to); var possible = false
            for (df in intArrayOf(-1, 1)) { val nf = Sq.file(m.to) + df; if (nf in 0..7 && b[Sq.of(nf, capR)] == P.make(P.PAWN, 1 - turn)) possible = true }
            if (!possible) newEp = -1
        }
        val drafted = Position(b, 1 - turn, c, newEp, hm, fm)
        // Keep the en-passant square only when a capture of it is legal. A pinned pawn must not split the repetition key.
        if (newEp >= 0 && drafted.legalMoves().none { drafted.isEnPassant(it) }) return Position(b, 1 - turn, c, -1, hm, fm)
        return drafted
    }

    fun legalMoves(onlyFrom: Int = -1): List<Move> {
        val pseudo = pseudoMoves(onlyFrom = onlyFrom)
        val res = ArrayList<Move>(pseudo.size)
        for (m in pseudo) if (!play(m).inCheck(turn)) res.add(m)
        return res
    }
    fun isLegal(m: Move) = legalMoves(m.from).contains(m)
    fun isCheckmate() = inCheck() && legalMoves().isEmpty()
    fun isStalemate() = !inCheck() && legalMoves().isEmpty()

    fun insufficientMaterial(): Boolean {
        var minors = 0; val bishopColors = HashSet<Boolean>(); var knights = 0
        for (s in 0 until 64) {
            val p = board[s]; when (P.type(p)) {
                P.PAWN, P.ROOK, P.QUEEN -> return false
                P.KNIGHT -> { minors++; knights++ }
                P.BISHOP -> { minors++; bishopColors.add(Sq.isLight(s)) }
            }
        }
        if (minors <= 1) return true
        return knights == 0 && bishopColors.size == 1
    }

    /**
     * Whether [color] can deliver checkmate by some legal continuation, including a cooperative opponent.
     * This is not "can force a win". A lone bishop or knight cannot mate a lone king. A bishop can mate a side that still has another piece.
     */
    fun canPossiblyMate(color: Int): Boolean {
        var pawns = 0; var rooks = 0; var queens = 0; var bishops = 0; var knights = 0; var oppMen = 0
        for (s in 0 until 64) {
            val pc = board[s]; if (pc == 0 || P.type(pc) == P.KING) continue
            if (P.color(pc) == color) when (P.type(pc)) {
                P.PAWN -> pawns++; P.ROOK -> rooks++; P.QUEEN -> queens++; P.BISHOP -> bishops++; P.KNIGHT -> knights++
            } else oppMen++
        }
        if (queens > 0 || rooks > 0 || pawns > 0) return true
        if (bishops >= 2 || knights >= 2 || (bishops >= 1 && knights >= 1)) return true
        if (bishops + knights == 0) return false
        return oppMen > 0
    }

    /** Key for repetition detection (board, side, castling, ep). */
    fun repetitionKey(): String = buildString { for (p in board) append(('a' + p)); append(turn); append(castling); append(ep) }

    fun fen(): String = buildString {
        for (r in 7 downTo 0) {
            var empty = 0
            for (f in 0..7) {
                val p = board[Sq.of(f, r)]
                if (p == 0) empty++ else { if (empty > 0) { append(empty); empty = 0 }; val l = P.letter(P.type(p)); append(if (P.isWhite(p)) l else l.lowercaseChar()) }
            }
            if (empty > 0) append(empty)
            if (r > 0) append('/')
        }
        append(if (turn == 0) " w " else " b ")
        val cs = buildString { if (castling and 1 != 0) append('K'); if (castling and 2 != 0) append('Q'); if (castling and 4 != 0) append('k'); if (castling and 8 != 0) append('q') }
        append(cs.ifEmpty { "-" }); append(' ')
        append(if (ep >= 0) Sq.name(ep) else "-"); append(' '); append(halfmove); append(' '); append(fullmove)
    }

    // ---------- SAN ----------
    fun san(m: Move, legal: List<Move> = legalMoves()): String {
        val p = board[m.from]; val type = P.type(p)
        val sb = StringBuilder()
        if (isCastle(m)) sb.append(if (Sq.file(m.to) == 6) "O-O" else "O-O-O")
        else {
            if (type == P.PAWN) {
                if (isCapture(m)) sb.append('a' + Sq.file(m.from)).append('x')
                sb.append(Sq.name(m.to))
                if (m.promo != 0) sb.append('=').append(P.letter(m.promo))
            } else {
                sb.append(P.letter(type))
                val rivals = legal.filter { it.to == m.to && it.from != m.from && board[it.from] == p }
                if (rivals.isNotEmpty()) {
                    val sameFile = rivals.any { Sq.file(it.from) == Sq.file(m.from) }
                    val sameRank = rivals.any { Sq.rank(it.from) == Sq.rank(m.from) }
                    if (!sameFile) sb.append('a' + Sq.file(m.from))
                    else if (!sameRank) sb.append('1' + Sq.rank(m.from))
                    else sb.append(Sq.name(m.from))
                }
                if (isCapture(m)) sb.append('x')
                sb.append(Sq.name(m.to))
            }
        }
        val after = play(m)
        if (after.inCheck()) sb.append(if (after.legalMoves().isEmpty()) '#' else '+')
        return sb.toString()
    }
    fun parseSan(san: String): Move {
        val clean = san.trim().replace("0-0-0", "O-O-O").replace("0-0", "O-O").trimEnd('+', '#', '!', '?').replace("e.p.", "").trim()
        val legal = legalMoves()
        for (m in legal) { if (san(m, legal).trimEnd('+', '#') == clean) return m }
        // tolerate missing "=" in promotions, e.g. e8Q
        for (m in legal) { if (san(m, legal).trimEnd('+', '#').replace("=", "") == clean.replace("=", "")) return m }
        throw IllegalArgumentException("illegal SAN '$san' in ${fen()}")
    }

    fun copyWithTurn(t: Int) = Position(board.copyOf(), t, castling, -1, halfmove, fullmove)

    companion object {
        val KNIGHT_D = arrayOf(intArrayOf(1, 2), intArrayOf(2, 1), intArrayOf(2, -1), intArrayOf(1, -2), intArrayOf(-1, -2), intArrayOf(-2, -1), intArrayOf(-2, 1), intArrayOf(-1, 2))
        val KING_D = arrayOf(intArrayOf(1, 0), intArrayOf(1, 1), intArrayOf(0, 1), intArrayOf(-1, 1), intArrayOf(-1, 0), intArrayOf(-1, -1), intArrayOf(0, -1), intArrayOf(1, -1))
        val ROOK_D = arrayOf(intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1))
        val BISHOP_D = arrayOf(intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, 1), intArrayOf(-1, -1))
        const val START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        fun start() = fromFen(START)

        /**
         * Strict FEN parser: 4–6 fields, exactly one king per side, no pawns on the back ranks,
         * side not to move may not be in check. Castling rights are dropped if king/rook are not home.
         * Set [requireKings]=false only for piece-movement mini-games.
         */
        fun fromFen(fen: String, requireKings: Boolean = true): Position {
            val parts = fen.trim().split(Regex("\\s+"))
            require(parts.size >= 4) { "FEN needs at least 4 fields: $fen" }
            val rows = parts[0].split('/')
            require(rows.size == 8) { "FEN needs 8 ranks: $fen" }
            val b = IntArray(64)
            for ((i, row) in rows.withIndex()) {
                val r = 7 - i; var f = 0
                for (c in row) {
                    if (c.isDigit()) f += c - '0' else { require(f < 8) { "rank too long: $fen" }; b[Sq.of(f, r)] = P.fromLetter(c); f++ }
                }
                require(f == 8) { "rank ${8 - i} has $f files: $fen" }
            }
            val turn = when (parts[1]) { "w" -> 0; "b" -> 1; else -> throw IllegalArgumentException("bad side: $fen") }
            var c = 0
            if (parts[2] != "-") for (ch in parts[2]) c = c or when (ch) { 'K' -> 1; 'Q' -> 2; 'k' -> 4; 'q' -> 8; else -> throw IllegalArgumentException("bad castling: $fen") }
            if (b[4] != P.KING) c = c and 3.inv()
            if (b[7] != P.ROOK) c = c and 1.inv()
            if (b[0] != P.ROOK) c = c and 2.inv()
            if (b[60] != P.make(P.KING, 1)) c = c and 12.inv()
            if (b[63] != P.make(P.ROOK, 1)) c = c and 4.inv()
            if (b[56] != P.make(P.ROOK, 1)) c = c and 8.inv()
            val ep = if (parts[3] == "-") -1 else Sq.parse(parts[3])
            val hm = parts.getOrNull(4)?.toIntOrNull() ?: 0
            val fm = parts.getOrNull(5)?.toIntOrNull() ?: 1
            val pos = Position(b, turn, c, ep, hm, fm)
            for (s in 0 until 8) require(P.type(b[s]) != P.PAWN && P.type(b[56 + s]) != P.PAWN) { "pawn on back rank: $fen" }
            if (requireKings) {
                require(b.count { it == P.KING } == 1 && b.count { it == P.make(P.KING, 1) } == 1) { "each side needs exactly one king: $fen" }
                require(!pos.inCheck(1 - turn)) { "side not to move is in check: $fen" }
            }
            return pos
        }
    }
}

enum class Outcome { ONGOING, CHECKMATE, STALEMATE, INSUFFICIENT, FIFTY_MOVES, REPETITION }

/** A game: position history with undo, SAN log and full draw rules. */
class Game(startFen: String = Position.START) {
    val startPosition: Position = Position.fromFen(startFen)
    private val positions = arrayListOf(startPosition)
    private val moveList = arrayListOf<Move>()
    private val sanList = arrayListOf<String>()
    val position get() = positions.last()
    val moves: List<Move> get() = moveList
    val sans: List<String> get() = sanList
    val ply get() = moveList.size
    val lastMove get() = moveList.lastOrNull()
    fun positionAt(ply: Int) = positions[ply]

    fun legalMoves(from: Int = -1) = position.legalMoves(from)
    fun play(m: Move): Boolean {
        val legal = position.legalMoves()
        if (m !in legal) return false
        sanList.add(position.san(m, legal)); moveList.add(m); positions.add(position.play(m))
        return true
    }
    fun playUci(u: String) = play(Move.parseUci(u))
    fun playSan(s: String) = play(position.parseSan(s))
    fun undo(): Boolean { if (moveList.isEmpty()) return false; moveList.removeAt(moveList.lastIndex); sanList.removeAt(sanList.lastIndex); positions.removeAt(positions.lastIndex); return true }

    fun outcome(): Outcome {
        val p = position
        val noMoves = p.legalMoves().isEmpty()
        if (noMoves) return if (p.inCheck()) Outcome.CHECKMATE else Outcome.STALEMATE
        if (p.insufficientMaterial()) return Outcome.INSUFFICIENT
        if (p.halfmove >= 100) return Outcome.FIFTY_MOVES
        val key = p.repetitionKey()
        if (positions.count { it.repetitionKey() == key } >= 3) return Outcome.REPETITION
        return Outcome.ONGOING
    }
    /** 0 white wins, 1 black wins, -1 draw, null ongoing. */
    fun winner(): Int? = when (outcome()) { Outcome.ONGOING -> null; Outcome.CHECKMATE -> 1 - position.turn; else -> -1 }
    fun copy(): Game { val g = Game(startPosition.fen()); for (m in moveList) g.play(m); return g }
}
