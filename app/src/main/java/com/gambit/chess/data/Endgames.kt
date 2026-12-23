package com.gambit.chess.data

import com.gambit.chess.game.GameState
import com.gambit.chess.game.Mv

/** What ends a drill: the mate or the promotion. */
enum class DrillGoal(val title: String) {
    MATE("Mate"),
    PROMOTE("Promote")
}

/** One endgame practice position: the winning side, the goal and the move limit. */
class EndgameDrill(
    val id: String,
    val name: String,
    val goal: String,
    val fen: String,
    val limitMoves: Int,
    val goalKind: DrillGoal
)

/**
 * The bundled endgame drills: a queen and a rook that have to mate a bare king, and a pawn
 * that has to promote. The player always takes the side that is to move in the position.
 */
object Endgames {

    val ALL: List<EndgameDrill> = listOf(
        EndgameDrill(
            id = "queen-mate",
            name = "Queen against king",
            goal = "Mate with the queen in 10 moves",
            fen = "4k3/8/8/8/8/8/8/3QK3 w - - 0 1",
            limitMoves = 10,
            goalKind = DrillGoal.MATE
        ),
        EndgameDrill(
            id = "rook-mate",
            name = "Rook against king",
            goal = "Mate with the rook in 16 moves",
            fen = "4k3/8/8/8/8/8/8/3RK3 w - - 0 1",
            limitMoves = 16,
            goalKind = DrillGoal.MATE
        ),
        EndgameDrill(
            id = "pawn-promote",
            name = "Pawn against king",
            goal = "Promote the pawn in 8 moves",
            fen = "k7/8/8/3K4/4P3/8/8/8 w - - 0 1",
            limitMoves = 8,
            goalKind = DrillGoal.PROMOTE
        )
    )

    fun byId(id: String?): EndgameDrill? = ALL.firstOrNull { it.id == id }
}

object EndgameRules {

    /** A drill is done the moment the move just played is a mate or a promotion. */
    fun finished(state: GameState, move: Int): Boolean {
        if (Mv.promo(move) != 0) return true
        return state.inCheck(state.side) && !state.hasLegalMove()
    }
}

/** The best result per drill: the fewest player moves a drill was finished in. */
object EndgameProgress {

    private const val SEP = ';'
    private const val PAIR = ':'

    fun decode(text: String): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for (part in text.split(SEP)) {
            val kv = part.split(PAIR)
            if (kv.size != 2) continue
            val moves = kv[1].toIntOrNull() ?: continue
            out[kv[0]] = moves
        }
        return out
    }

    fun encode(best: Map<String, Int>): String =
        best.entries.joinToString(SEP.toString()) { "${it.key}$PAIR${it.value}" }

    /** Keeps the better result: the drill with fewer moves wins. */
    fun record(best: Map<String, Int>, id: String, moves: Int): Map<String, Int> {
        val out = LinkedHashMap(best)
        val old = out[id]
        if (old == null || moves < old) out[id] = moves
        return out
    }
}
