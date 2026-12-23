package com.gambit.chess.data

import com.gambit.chess.game.Analysis
import com.gambit.chess.game.GameState
import com.gambit.chess.game.WHITE

enum class PuzzleGoal(val label: String) {
    MATE("Mate in one"),
    MATE_IN_2("Mate in two"),
    WIN("Win material")
}

class Puzzle(
    val id: String,
    val fen: String,
    val goal: PuzzleGoal,
    val theme: String,
    val hint: String,
    val solution: String
)

/**
 * The bundled tactics set. Every position is checked by the test suite: a mate puzzle
 * must have a mate in one, a mate-in-two must force mate in two, and a material puzzle
 * must improve the evaluation by at least [PuzzleRules.WIN_MARGIN] centipawns.
 */
object Puzzles {

    const val WIN_MARGIN = 250

    val ALL: List<Puzzle> = listOf(
        Puzzle(
            id = "back-rank-rook",
            fen = "6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1",
            goal = PuzzleGoal.MATE,
            theme = "Back rank",
            hint = "The king is boxed in by its own pawns. Bring the rook to the eighth rank.",
            solution = "1. Ra8#"
        ),
        Puzzle(
            id = "back-rank-queen",
            fen = "6k1/5ppp/8/8/8/8/3Q4/6K1 w - - 0 1",
            goal = PuzzleGoal.MATE,
            theme = "Back rank",
            hint = "One move puts the queen on the eighth rank, right where the pawns end.",
            solution = "1. Qd8#"
        ),
        Puzzle(
            id = "king-closes-the-net",
            fen = "7k/8/6K1/8/8/8/8/3Q4 w - - 0 1",
            goal = PuzzleGoal.MATE,
            theme = "King and queen",
            hint = "Your king already covers g7 and h7. The queen only has to reach the eighth.",
            solution = "1. Qd8#"
        ),
        Puzzle(
            id = "scholars-mate",
            fen = "r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4",
            goal = PuzzleGoal.MATE,
            theme = "Attacking the weak point",
            hint = "The bishop on c4 points at f7. Nothing defends the square but the king.",
            solution = "1. Qxf7#"
        ),
        Puzzle(
            id = "smothered",
            fen = "6rk/6p1/6KN/8/8/8/8/8 w - - 0 1",
            goal = PuzzleGoal.MATE,
            theme = "Smothered mate",
            hint = "The rook and the pawn take away the king's own squares. A knight check ends it.",
            solution = "1. Nf7#"
        ),
        Puzzle(
            id = "deflect-the-rook",
            fen = "r5k1/5ppp/8/8/8/8/4QPPP/4R1K1 w - - 0 1",
            goal = PuzzleGoal.MATE_IN_2,
            theme = "Deflection",
            hint = "Sacrifice the queen on the eighth. The rook on a8 has to take, and then your rook finishes.",
            solution = "1. Qe8+ Rxe8 2. Rxe8#"
        ),
        Puzzle(
            id = "win-the-queen",
            fen = "4k3/8/8/3q4/4P3/8/8/4K3 w - - 0 1",
            goal = PuzzleGoal.WIN,
            theme = "Free piece",
            hint = "The queen sits right in front of the pawn.",
            solution = "1. exd5"
        ),
        Puzzle(
            id = "win-the-rook",
            fen = "4k3/8/8/8/3r4/8/3Q4/4K3 w - - 0 1",
            goal = PuzzleGoal.WIN,
            theme = "Free piece",
            hint = "The rook is on the queen's file with nothing to defend it.",
            solution = "1. Qxd4"
        ),
        Puzzle(
            id = "bishop-takes-the-queen",
            fen = "4k3/8/8/8/5q2/8/8/2B1K3 w - - 0 1",
            goal = PuzzleGoal.WIN,
            theme = "Long diagonal",
            hint = "Follow the diagonal from c1; the queen is standing in front of it.",
            solution = "1. Bxf4"
        ),
        Puzzle(
            id = "in-check-win-the-queen",
            fen = "4k3/8/8/8/4q3/8/5N2/4K3 w - - 0 1",
            goal = PuzzleGoal.WIN,
            theme = "In check",
            hint = "You are in check. One piece both blocks the check and takes the queen.",
            solution = "1. Nxe4"
        ),
        Puzzle(
            id = "long-diagonal-rook",
            fen = "r6k/8/8/8/8/8/6B1/4K3 w - - 0 1",
            goal = PuzzleGoal.WIN,
            theme = "Long diagonal",
            hint = "The bishop on g2 and the rook on a8 are on the same diagonal.",
            solution = "1. Bxa8"
        )
    )

    fun byId(id: String): Puzzle? = ALL.firstOrNull { it.id == id }

    /** The puzzle for the given local day, the same one all day long. */
    fun dailyIndex(epochDay: Long): Int {
        val n = ALL.size
        return (((epochDay % n) + n) % n).toInt()
    }

    fun daily(epochDay: Long): Puzzle = ALL[dailyIndex(epochDay)]
}

object PuzzleRules {

    /** True when [move] solves the puzzle's goal in the position [fen]. */
    fun solved(fen: String, move: Int, goal: PuzzleGoal): Boolean {
        val state = GameState()
        if (!state.setFen(fen)) return false
        if (!state.isLegal(move)) return false

        val player = state.side
        val before = Analysis.staticEval(state)
        state.makeMove(move)

        return when (goal) {
            PuzzleGoal.MATE -> isMate(state)
            PuzzleGoal.MATE_IN_2 -> forcesMateInOne(state)
            PuzzleGoal.WIN -> {
                val after = Analysis.staticEval(state)
                val gain = if (player == WHITE) after - before else before - after
                gain >= Puzzles.WIN_MARGIN || isMate(state)
            }
        }
    }

    /** Does the position have a move that checkmates right away? */
    fun hasMateInOne(state: GameState): Boolean = Analysis.hasMateInOne(state)

    /** Is the side to move checkmated? */
    fun isMate(state: GameState): Boolean = state.inCheck(state.side) && !state.hasLegalMove()

    /**
     * The side to move (the opponent of the player who just moved) is mated on every
     * reply: no reply escapes a mate in one.
     */
    fun forcesMateInOne(state: GameState): Boolean {
        if (isMate(state)) return true
        val replies = state.legalMoves()
        if (replies.size == 0) return false // stalemate is not a mate
        for (i in 0 until replies.size) {
            val r = replies.moves[i]
            state.makeMove(r)
            val ok = hasMateInOne(state)
            state.unmakeMove()
            if (!ok) return false
        }
        return true
    }
}

/** Local daily-puzzle progress: a streak that resets when a day is missed. */
data class PuzzleState(
    val streak: Int = 0,
    val best: Int = 0,
    val solved: Int = 0,
    val lastSolvedDay: Long = -1L
) {
    fun activeStreak(today: Long): Int = if (lastSolvedDay >= today - 1) streak else 0

    fun solvedToday(today: Long): Boolean = lastSolvedDay == today
}

object PuzzleProgress {
    fun afterSolve(state: PuzzleState, today: Long): PuzzleState {
        if (state.lastSolvedDay == today) return state
        val next = if (state.lastSolvedDay == today - 1) state.streak + 1 else 1
        return state.copy(
            streak = next,
            best = maxOf(state.best, next),
            solved = state.solved + 1,
            lastSolvedDay = today
        )
    }
}

/**
 * The local log of the days whose puzzle was solved, kept in plain text as epoch days.
 * It feeds the past-puzzle archive: a day whose puzzle was solved carries a tick.
 */
object PuzzleLog {

    /** How many days the past-puzzle archive shows, and how many the log keeps. */
    const val DAYS = 30

    fun decode(text: String): Set<Long> {
        if (text.isEmpty()) return emptySet()
        val out = HashSet<Long>()
        for (part in text.split(',')) {
            val day = part.trim().toLongOrNull() ?: continue
            out.add(day)
        }
        return out
    }

    fun encode(days: Set<Long>): String = days.sorted().joinToString(",")

    /** The log with [day] solved; days older than the thirty-day window drop off. */
    fun afterSolve(days: Set<Long>, day: Long, today: Long): Set<Long> {
        val first = today - DAYS + 1
        val out = HashSet<Long>()
        for (d in days) if (d >= first) out.add(d)
        out.add(day)
        return out
    }
}

/** One day of the past-puzzle archive: that day's puzzle, and whether it was solved. */
class ArchiveDay(val day: Long, val puzzle: Puzzle, val solved: Boolean)

/**
 * The past-puzzle archive: the puzzle of each of the last thirty local days, newest
 * first, with the tick on the days the log says were solved.
 */
object PuzzleArchive {
    fun recent(today: Long, solvedDays: Set<Long>): List<ArchiveDay> =
        (0 until PuzzleLog.DAYS).map { back ->
            val day = today - back
            ArchiveDay(day, Puzzles.daily(day), solvedDays.contains(day))
        }
}
