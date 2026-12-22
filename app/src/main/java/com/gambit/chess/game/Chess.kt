package com.gambit.chess.game

const val EMPTY = 0
const val PAWN = 1
const val KNIGHT = 2
const val BISHOP = 3
const val ROOK = 4
const val QUEEN = 5
const val KING = 6

const val WHITE = 0
const val BLACK = 8

fun typeOf(p: Int): Int = p and 7
fun colorOf(p: Int): Int = p and 8

fun pieceLetter(p: Int): String = when (typeOf(p)) {
    PAWN -> "P"
    KNIGHT -> "N"
    BISHOP -> "B"
    ROOK -> "R"
    QUEEN -> "Q"
    KING -> "K"
    else -> ""
}

fun pieceName(p: Int): String = when (typeOf(p)) {
    PAWN -> "Pawn"
    KNIGHT -> "Knight"
    BISHOP -> "Bishop"
    ROOK -> "Rook"
    QUEEN -> "Queen"
    KING -> "King"
    else -> "Piece"
}

val TYPE_VALUES = intArrayOf(0, 100, 320, 330, 500, 900, 0)

fun squareName(sq: Int): String =
    (('a'.code + (sq and 7)).toChar()).toString() + (('1'.code + (sq shr 3)).toChar()).toString()

fun indexOf(square: String): Int {
    if (square.length < 2) return -1
    val f = square[0] - 'a'
    val r = square[1] - '1'
    if (f < 0 || f > 7 || r < 0 || r > 7) return -1
    return r * 8 + f
}

class MoveList {
    val moves = IntArray(256)
    var size = 0

    fun add(m: Int) {
        if (size < 256) {
            moves[size] = m
            size++
        }
    }

    fun toList(): List<Int> {
        val out = ArrayList<Int>(size)
        for (i in 0 until size) out.add(moves[i])
        return out
    }
}

object Mv {
    const val NORMAL = 0
    const val DOUBLE = 1
    const val EN_PASSANT = 2
    const val CASTLE_K = 3
    const val CASTLE_Q = 4
    const val PROMOTION = 5

    fun of(from: Int, to: Int, promo: Int = 0, flag: Int = 0): Int =
        from or (to shl 6) or (promo shl 12) or (flag shl 15)

    fun from(m: Int): Int = m and 63
    fun to(m: Int): Int = (m ushr 6) and 63
    fun promo(m: Int): Int = (m ushr 12) and 7
    fun flag(m: Int): Int = (m ushr 15) and 7
}

class GameState {
    val board = IntArray(64)
    var side = WHITE
    var castling = 15
    var ep = -1
    var halfmove = 0
    var fullmove = 1

    private val kings = intArrayOf(4, 60)
    private val undoStack = ArrayList<Undo>()

    class Undo(
        val move: Int,
        val captured: Int,
        val capSq: Int,
        val castling: Int,
        val ep: Int,
        val halfmove: Int
    )

    init {
        setupStart()
    }

    fun setupStart() {
        board.fill(EMPTY)
        val back = intArrayOf(ROOK, KNIGHT, BISHOP, QUEEN, KING, BISHOP, KNIGHT, ROOK)
        for (f in 0..7) {
            board[f] = back[f] or WHITE
            board[8 + f] = PAWN or WHITE
            board[48 + f] = PAWN or BLACK
            board[56 + f] = back[f] or BLACK
        }
        side = WHITE
        castling = 15
        ep = -1
        halfmove = 0
        fullmove = 1
        kings[0] = 4
        kings[1] = 60
        undoStack.clear()
    }

    fun copyFrom(other: GameState) {
        System.arraycopy(other.board, 0, board, 0, 64)
        side = other.side
        castling = other.castling
        ep = other.ep
        halfmove = other.halfmove
        fullmove = other.fullmove
        kings[0] = other.kings[0]
        kings[1] = other.kings[1]
        undoStack.clear()
    }

    fun clone(): GameState = GameState().also { it.copyFrom(this) }

    fun kingSquare(color: Int): Int = kings[if (color == WHITE) 0 else 1]

    fun inCheck(color: Int = side): Boolean =
        isAttacked(kings[if (color == WHITE) 0 else 1], (color xor 8) and 8)

    fun isAttacked(sq: Int, by: Int): Boolean {
        val f = sq and 7
        val r = sq shr 3

        if (by == WHITE) {
            if (r > 0) {
                if (f > 0 && board[sq - 9] == (PAWN or WHITE)) return true
                if (f < 7 && board[sq - 7] == (PAWN or WHITE)) return true
            }
        } else {
            if (r < 7) {
                if (f > 0 && board[sq + 7] == (PAWN or BLACK)) return true
                if (f < 7 && board[sq + 9] == (PAWN or BLACK)) return true
            }
        }

        for (i in 0 until 8) {
            val nf = f + KN_DF[i]
            val nr = r + KN_DR[i]
            if (nf < 0 || nf > 7 || nr < 0 || nr > 7) continue
            if (board[nr * 8 + nf] == (KNIGHT or by)) return true
        }

        for (i in 0 until 8) {
            val nf = f + KG_DF[i]
            val nr = r + KG_DR[i]
            if (nf < 0 || nf > 7 || nr < 0 || nr > 7) continue
            if (board[nr * 8 + nf] == (KING or by)) return true
        }

        for (d in 0..3) {
            var nf = f + BD_DF[d]
            var nr = r + BD_DR[d]
            while (nf in 0..7 && nr in 0..7) {
                val p = board[nr * 8 + nf]
                if (p != EMPTY) {
                    if (colorOf(p) == by && (typeOf(p) == BISHOP || typeOf(p) == QUEEN)) return true
                    break
                }
                nf += BD_DF[d]
                nr += BD_DR[d]
            }
        }

        for (d in 0..3) {
            var nf = f + RD_DF[d]
            var nr = r + RD_DR[d]
            while (nf in 0..7 && nr in 0..7) {
                val p = board[nr * 8 + nf]
                if (p != EMPTY) {
                    if (colorOf(p) == by && (typeOf(p) == ROOK || typeOf(p) == QUEEN)) return true
                    break
                }
                nf += RD_DF[d]
                nr += RD_DR[d]
            }
        }

        return false
    }

    fun generateMoves(out: MoveList, capturesOnly: Boolean = false) {
        val us = side
        for (from in 0..63) {
            val p = board[from]
            if (p == EMPTY || colorOf(p) != us) continue
            when (typeOf(p)) {
                PAWN -> genPawn(from, us, out, capturesOnly)
                KNIGHT -> genStep(from, us, out, capturesOnly, KN_DF, KN_DR)
                BISHOP -> genSlide(from, us, out, capturesOnly, BD_DF, BD_DR)
                ROOK -> genSlide(from, us, out, capturesOnly, RD_DF, RD_DR)
                QUEEN -> {
                    genSlide(from, us, out, capturesOnly, BD_DF, BD_DR)
                    genSlide(from, us, out, capturesOnly, RD_DF, RD_DR)
                }
                KING -> genKing(from, us, out, capturesOnly)
            }
        }
    }

    private fun genStep(from: Int, us: Int, out: MoveList, capsOnly: Boolean, df: IntArray, dr: IntArray) {
        val f = from and 7
        val r = from shr 3
        for (i in 0 until 8) {
            val nf = f + df[i]
            val nr = r + dr[i]
            if (nf < 0 || nf > 7 || nr < 0 || nr > 7) continue
            val to = nr * 8 + nf
            val t = board[to]
            if (t != EMPTY && colorOf(t) == us) continue
            if (capsOnly && t == EMPTY) continue
            out.add(Mv.of(from, to))
        }
    }

    private fun genSlide(from: Int, us: Int, out: MoveList, capsOnly: Boolean, df: IntArray, dr: IntArray) {
        val f0 = from and 7
        val r0 = from shr 3
        for (d in 0..3) {
            var nf = f0 + df[d]
            var nr = r0 + dr[d]
            while (nf in 0..7 && nr in 0..7) {
                val to = nr * 8 + nf
                val t = board[to]
                if (t == EMPTY) {
                    if (!capsOnly) out.add(Mv.of(from, to))
                } else {
                    if (colorOf(t) != us) out.add(Mv.of(from, to))
                    break
                }
                nf += df[d]
                nr += dr[d]
            }
        }
    }

    private fun genPawn(from: Int, us: Int, out: MoveList, capsOnly: Boolean) {
        val dir = if (us == WHITE) 8 else -8
        val startRank = if (us == WHITE) 1 else 6
        val promoRank = if (us == WHITE) 7 else 0
        val f = from and 7
        val r = from shr 3
        val one = from + dir

        if (one in 0..63) {
            if (board[one] == EMPTY) {
                if ((one shr 3) == promoRank) {
                    if (!capsOnly) addPromotions(from, one, out)
                } else if (!capsOnly) {
                    out.add(Mv.of(from, one))
                    if (r == startRank) {
                        val two = from + 2 * dir
                        if (board[two] == EMPTY) out.add(Mv.of(from, two, 0, Mv.DOUBLE))
                    }
                }
            }

            for (dfi in intArrayOf(-1, 1)) {
                val nf = f + dfi
                if (nf < 0 || nf > 7) continue
                val to = one + dfi
                if (to < 0 || to > 63) continue
                val t = board[to]
                if (t != EMPTY && colorOf(t) != us) {
                    if ((to shr 3) == promoRank) addPromotions(from, to, out) else out.add(Mv.of(from, to))
                } else if (to == ep && ep >= 0) {
                    out.add(Mv.of(from, to, 0, Mv.EN_PASSANT))
                }
            }
        }
    }

    private fun addPromotions(from: Int, to: Int, out: MoveList) {
        out.add(Mv.of(from, to, QUEEN, Mv.PROMOTION))
        out.add(Mv.of(from, to, ROOK, Mv.PROMOTION))
        out.add(Mv.of(from, to, BISHOP, Mv.PROMOTION))
        out.add(Mv.of(from, to, KNIGHT, Mv.PROMOTION))
    }

    private fun genKing(from: Int, us: Int, out: MoveList, capsOnly: Boolean) {
        val f = from and 7
        val r = from shr 3
        for (i in 0 until 8) {
            val nf = f + KG_DF[i]
            val nr = r + KG_DR[i]
            if (nf < 0 || nf > 7 || nr < 0 || nr > 7) continue
            val to = nr * 8 + nf
            val t = board[to]
            if (t != EMPTY && colorOf(t) == us) continue
            if (capsOnly && t == EMPTY) continue
            out.add(Mv.of(from, to))
        }
        if (!capsOnly) genCastles(us, out)
    }

    private fun genCastles(us: Int, out: MoveList) {
        val them = (us xor 8) and 8
        if (us == WHITE) {
            if ((castling and 1) != 0 && board[5] == EMPTY && board[6] == EMPTY &&
                typeOf(board[7]) == ROOK && colorOf(board[7]) == WHITE &&
                !isAttacked(4, them) && !isAttacked(5, them) && !isAttacked(6, them)
            ) {
                out.add(Mv.of(4, 6, 0, Mv.CASTLE_K))
            }
            if ((castling and 2) != 0 && board[3] == EMPTY && board[2] == EMPTY && board[1] == EMPTY &&
                typeOf(board[0]) == ROOK && colorOf(board[0]) == WHITE &&
                !isAttacked(4, them) && !isAttacked(3, them) && !isAttacked(2, them)
            ) {
                out.add(Mv.of(4, 2, 0, Mv.CASTLE_Q))
            }
        } else {
            if ((castling and 4) != 0 && board[61] == EMPTY && board[62] == EMPTY &&
                typeOf(board[63]) == ROOK && colorOf(board[63]) == BLACK &&
                !isAttacked(60, them) && !isAttacked(61, them) && !isAttacked(62, them)
            ) {
                out.add(Mv.of(60, 62, 0, Mv.CASTLE_K))
            }
            if ((castling and 8) != 0 && board[59] == EMPTY && board[58] == EMPTY && board[57] == EMPTY &&
                typeOf(board[56]) == ROOK && colorOf(board[56]) == BLACK &&
                !isAttacked(60, them) && !isAttacked(59, them) && !isAttacked(58, them)
            ) {
                out.add(Mv.of(60, 58, 0, Mv.CASTLE_Q))
            }
        }
    }

    fun isLegal(m: Int): Boolean {
        val us = side
        makeMove(m)
        val ok = !isAttacked(kings[if (us == WHITE) 0 else 1], (us xor 8) and 8)
        unmakeMove()
        return ok
    }

    fun legalMoves(capturesOnly: Boolean = false): MoveList {
        val pseudo = MoveList()
        generateMoves(pseudo, capturesOnly)
        val res = MoveList()
        for (i in 0 until pseudo.size) {
            val m = pseudo.moves[i]
            if (isLegal(m)) res.add(m)
        }
        return res
    }

    fun movesFrom(sq: Int): List<Int> {
        val all = legalMoves()
        val res = ArrayList<Int>(8)
        for (i in 0 until all.size) {
            val m = all.moves[i]
            if (Mv.from(m) == sq) res.add(m)
        }
        return res
    }

    fun hasLegalMove(): Boolean = legalMoves().size > 0

    fun makeMove(m: Int) {
        val from = Mv.from(m)
        val to = Mv.to(m)
        val flag = Mv.flag(m)
        val promo = Mv.promo(m)
        val moving = board[from]
        val color = colorOf(moving)

        val capSq = if (flag == Mv.EN_PASSANT) (if (color == WHITE) to - 8 else to + 8) else to
        val captured = board[capSq]

        undoStack.add(Undo(m, captured, capSq, castling, ep, halfmove))

        board[capSq] = EMPTY
        board[from] = EMPTY
        board[to] = if (promo != 0) promo or color else moving

        if (typeOf(moving) == KING) kings[if (color == WHITE) 0 else 1] = to

        if (flag == Mv.CASTLE_K) {
            if (color == WHITE) {
                board[5] = board[7]
                board[7] = EMPTY
            } else {
                board[61] = board[63]
                board[63] = EMPTY
            }
        } else if (flag == Mv.CASTLE_Q) {
            if (color == WHITE) {
                board[3] = board[0]
                board[0] = EMPTY
            } else {
                board[59] = board[56]
                board[56] = EMPTY
            }
        }

        castling = castling and CASTLE_MASK[from] and CASTLE_MASK[to]
        ep = if (flag == Mv.DOUBLE) (from + to) / 2 else -1
        halfmove = if (typeOf(moving) == PAWN || captured != EMPTY) 0 else halfmove + 1
        if (color == BLACK) fullmove++
        side = (side xor 8) and 8
    }

    fun unmakeMove() {
        if (undoStack.isEmpty()) return
        val u = undoStack.removeAt(undoStack.size - 1)
        val m = u.move
        val from = Mv.from(m)
        val to = Mv.to(m)
        val flag = Mv.flag(m)
        val color = (side xor 8) and 8

        val landed = board[to]
        board[from] = if (Mv.promo(m) != 0) (PAWN or color) else landed
        board[to] = EMPTY
        if (u.captured != EMPTY) board[u.capSq] = u.captured

        if (flag == Mv.CASTLE_K) {
            if (color == WHITE) {
                board[7] = board[5]
                board[5] = EMPTY
            } else {
                board[63] = board[61]
                board[61] = EMPTY
            }
        } else if (flag == Mv.CASTLE_Q) {
            if (color == WHITE) {
                board[0] = board[3]
                board[3] = EMPTY
            } else {
                board[56] = board[59]
                board[59] = EMPTY
            }
        }

        if (typeOf(board[from]) == KING) kings[if (color == WHITE) 0 else 1] = from

        castling = u.castling
        ep = u.ep
        halfmove = u.halfmove
        if (color == BLACK) fullmove--
        side = color
    }

    fun toFen(): String {
        val sb = StringBuilder()
        for (rank in 7 downTo 0) {
            var empty = 0
            for (file in 0..7) {
                val p = board[rank * 8 + file]
                if (p == EMPTY) {
                    empty++
                } else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    val letter = when (typeOf(p)) {
                        PAWN -> "p"
                        KNIGHT -> "n"
                        BISHOP -> "b"
                        ROOK -> "r"
                        QUEEN -> "q"
                        KING -> "k"
                        else -> ""
                    }
                    sb.append(if (colorOf(p) == WHITE) letter.uppercase() else letter)
                }
            }
            if (empty > 0) sb.append(empty)
            if (rank > 0) sb.append('/')
        }
        sb.append(' ')
        sb.append(if (side == WHITE) 'w' else 'b')
        sb.append(' ')
        val rights = StringBuilder()
        if ((castling and 1) != 0) rights.append('K')
        if ((castling and 2) != 0) rights.append('Q')
        if ((castling and 4) != 0) rights.append('k')
        if ((castling and 8) != 0) rights.append('q')
        sb.append(if (rights.isEmpty()) "-" else rights.toString())
        sb.append(' ')
        sb.append(if (ep < 0) "-" else squareName(ep))
        sb.append(' ').append(halfmove).append(' ').append(fullmove)
        return sb.toString()
    }

    fun setFen(fen: String): Boolean {
        val parts = fen.trim().split(" ").filter { it.isNotEmpty() }
        if (parts.size < 4) return false
        val squares = IntArray(64)
        var rank = 7
        var file = 0
        var whiteKings = 0
        var blackKings = 0
        for (ch in parts[0]) {
            when {
                ch == '/' -> {
                    rank--
                    file = 0
                }
                ch in '1'..'8' -> file += ch - '0'
                else -> {
                    val t = when (ch.lowercaseChar()) {
                        'p' -> PAWN
                        'n' -> KNIGHT
                        'b' -> BISHOP
                        'r' -> ROOK
                        'q' -> QUEEN
                        'k' -> KING
                        else -> return false
                    }
                    if (rank < 0 || rank > 7 || file > 7) return false
                    val color = if (ch.isUpperCase()) WHITE else BLACK
                    squares[rank * 8 + file] = t or color
                    if (t == KING) {
                        if (color == WHITE) whiteKings++ else blackKings++
                    }
                    file++
                }
            }
        }
        if (whiteKings != 1 || blackKings != 1) return false

        System.arraycopy(squares, 0, board, 0, 64)
        for (i in 0..63) {
            val p = board[i]
            if (typeOf(p) == KING && p != EMPTY) kings[if (colorOf(p) == WHITE) 0 else 1] = i
        }

        side = if (parts[1].startsWith("b")) BLACK else WHITE

        castling = 0
        if (parts[2].contains('K')) castling = castling or 1
        if (parts[2].contains('Q')) castling = castling or 2
        if (parts[2].contains('k')) castling = castling or 4
        if (parts[2].contains('q')) castling = castling or 8

        ep = if (parts[3] == "-") -1 else indexOf(parts[3])
        halfmove = parts.getOrNull(4)?.toIntOrNull() ?: 0
        fullmove = parts.getOrNull(5)?.toIntOrNull() ?: 1
        undoStack.clear()
        return true
    }

    fun positionKey(): Long {
        var h = -0x61c8864680b583ebL
        for (i in 0..63) h = h * 31 + board[i].toLong()
        h = h * 31 + side.toLong()
        h = h * 31 + castling.toLong()
        h = h * 31 + ep.toLong()
        return h
    }

    fun insufficientMaterial(): Boolean {
        var knights = 0
        var bishops = 0
        var bishopShades = 0
        var heavy = 0
        for (i in 0..63) {
            val p = board[i]
            if (p == EMPTY) continue
            when (typeOf(p)) {
                PAWN, ROOK, QUEEN -> heavy++
                KNIGHT -> knights++
                BISHOP -> {
                    bishops++
                    bishopShades = bishopShades or (if (((i shr 3) + (i and 7)) % 2 == 0) 1 else 2)
                }
            }
        }
        if (heavy > 0) return false
        if (knights == 0 && bishops == 0) return true
        if (knights == 1 && bishops == 0) return true
        if (knights == 0 && bishops == 1) return true
        if (knights == 0 && bishops > 1 && bishopShades != 3) return true
        return false
    }

    fun materialScore(): Int {
        var s = 0
        for (i in 0..63) {
            val p = board[i]
            if (p == EMPTY) continue
            val v = VALUE[typeOf(p)]
            if (colorOf(p) == WHITE) s += v else s -= v
        }
        return s
    }

    companion object {
        val KN_DF = intArrayOf(1, 2, 2, 1, -1, -2, -2, -1)
        val KN_DR = intArrayOf(2, 1, -1, -2, -2, -1, 1, 2)
        val KG_DF = intArrayOf(1, 1, 0, -1, -1, -1, 0, 1)
        val KG_DR = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)
        val BD_DF = intArrayOf(1, 1, -1, -1)
        val BD_DR = intArrayOf(1, -1, 1, -1)
        val RD_DF = intArrayOf(1, -1, 0, 0)
        val RD_DR = intArrayOf(0, 0, 1, -1)

        val VALUE = intArrayOf(0, 100, 320, 330, 500, 900, 20000)

        val CASTLE_MASK = IntArray(64) { 15 }.also { m ->
            m[0] = 15 and 2.inv()
            m[4] = 15 and 1.inv() and 2.inv()
            m[7] = 15 and 1.inv()
            m[56] = 15 and 8.inv()
            m[60] = 15 and 4.inv() and 8.inv()
            m[63] = 15 and 4.inv()
        }
    }
}

fun san(state: GameState, m: Int): String {
    val from = Mv.from(m)
    val to = Mv.to(m)
    val moving = state.board[from]
    val t = typeOf(moving)
    val flag = Mv.flag(m)
    val promo = Mv.promo(m)
    val capture = state.board[to] != EMPTY || flag == Mv.EN_PASSANT
    val sb = StringBuilder()

    if (flag == Mv.CASTLE_K) {
        sb.append("O-O")
    } else if (flag == Mv.CASTLE_Q) {
        sb.append("O-O-O")
    } else {
        if (t == PAWN) {
            if (capture) sb.append(('a'.code + (from and 7)).toChar()).append('x')
        } else {
            sb.append(pieceLetter(moving))
            val all = state.legalMoves()
            var sameFile = false
            var sameRank = false
            var ambiguous = false
            for (i in 0 until all.size) {
                val o = all.moves[i]
                if (o == m) continue
                if (Mv.to(o) != to) continue
                val other = state.board[Mv.from(o)]
                if (typeOf(other) != t || colorOf(other) != colorOf(moving)) continue
                ambiguous = true
                if ((Mv.from(o) and 7) == (from and 7)) sameFile = true
                if ((Mv.from(o) shr 3) == (from shr 3)) sameRank = true
            }
            if (ambiguous) {
                if (!sameFile) {
                    sb.append(('a'.code + (from and 7)).toChar())
                } else if (!sameRank) {
                    sb.append(('1'.code + (from shr 3)).toChar())
                } else {
                    sb.append(squareName(from))
                }
            }
            if (capture) sb.append('x')
        }
        sb.append(squareName(to))
        if (promo != 0) sb.append('=').append(pieceLetter(promo))
    }

    state.makeMove(m)
    val opponent = state.side
    if (state.inCheck(opponent)) {
        sb.append(if (state.hasLegalMove()) "+" else "#")
    }
    state.unmakeMove()

    return sb.toString()
}
