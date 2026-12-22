package com.gambit.chess.data

import com.gambit.chess.game.GameState
import com.gambit.chess.game.san

/** A short opening line: a name, the idea behind it, the moves and a note per move. */
class Opening(
    val id: String,
    val name: String,
    val idea: String,
    val trainWhite: Boolean,
    val moves: List<String>,
    val notes: List<String>
)

object Openings {

    val ALL: List<Opening> = listOf(
        Opening(
            id = "italian",
            name = "Italian Game",
            idea = "White develops fast and aims the bishop at f7, the weakest point in the black camp.",
            trainWhite = true,
            moves = listOf("e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5", "c3", "Nf6", "d3", "d6", "O-O", "O-O"),
            notes = listOf(
                "Take the centre.",
                "Black answers in the centre.",
                "Attack e5 and bring a piece out.",
                "Defend e5 by developing.",
                "The bishop eyes f7.",
                "Black copies the plan.",
                "Prepare d4, the pawn break the line is built on.",
                "Black develops and hits e4.",
                "Support e4 with a small move, keeping the slow-build plan.",
                "Black makes room for the bishop.",
                "King to safety, rook to the centre file.",
                "Both sides are developed; the middlegame starts."
            )
        ),
        Opening(
            id = "najdorf",
            name = "Sicilian Najdorf",
            idea = "Black gives up the centre for a counterattack on the queenside and the dark squares.",
            trainWhite = false,
            moves = listOf("e4", "c5", "Nf3", "d6", "d4", "cxd4", "Nxd4", "Nf6", "Nc3", "a6", "Be3", "e5", "Nb3", "Be6"),
            notes = listOf(
                "White takes the centre immediately.",
                "The Sicilian: strike at d4 from the side.",
                "White develops and prepares d4.",
                "…black holds the centre with the small pawn move.",
                "White opens the centre.",
                "Black trades a wing pawn for the central pawn.",
                "White's knight is left well placed.",
                "Black attacks e4 and develops.",
                "White defends e4 with the knight.",
                "The Najdorf move: takes b5 away from the white pieces.",
                "White develops the bishop to e3.",
                "Black takes the centre and attacks the knight.",
                "The knight steps back.",
                "Black develops the bishop and keeps an eye on the d5 square."
            )
        ),
        Opening(
            id = "qgd",
            name = "Queen's Gambit Declined",
            idea = "Black holds d5 solidly, develops, and lets White's bishop look at nothing.",
            trainWhite = false,
            moves = listOf("d4", "d5", "c4", "e6", "Nc3", "Nf6", "Bg5", "Be7", "e3", "O-O", "Nf3", "h6"),
            notes = listOf(
                "White starts with the queen's pawn.",
                "Black takes a share of the centre.",
                "The gambit: offer a pawn for the centre.",
                "Declining: the pawn on e6 supports d5.",
                "White puts pressure on d5.",
                "Black develops and eyes e4.",
                "The bishop attacks the knight on f6.",
                "Black puts the bishop on e7 and prepares to castle.",
                "White supports d4.",
                "Black castles and puts the king out of the centre.",
                "White develops the last piece.",
                "Black asks the bishop on g5 what its plan is."
            )
        ),
        Opening(
            id = "kid",
            name = "King's Indian Defence",
            idea = "Black lets White take the centre, then strikes it with ...e5 and "...c5".",
            trainWhite = false,
            moves = listOf("d4", "Nf6", "c4", "g6", "Nc3", "Bg7", "e4", "d6", "Nf3", "O-O", "Be2", "e5"),
            notes = listOf(
                "White takes the centre.",
                "Black controls e4 from a distance.",
                "White expands on the queenside.",
                "Black prepares the fianchetto.",
                "White develops.",
                "Black puts the bishop on the long diagonal.",
                "White builds the big centre.",
                "Black opens the bishop's diagonal and prepares ...e5.",
                "White develops.",
                "Black castles.",
                "White prepares to castle.",
                "Black strikes the centre; the game starts."
            )
        )
    )

    fun byId(id: String?): Opening? = ALL.firstOrNull { it.id == id }

    /** Removes the check and annotation marks so "Qxf7#", "Qxf7+" and "Qxf7" compare equal. */
    private fun normalize(s: String): String = s.trim().trimEnd('+', '#', '!', '?')

    /**
     * Finds the legal move in [state] whose SAN matches [text]. Works on the move
     * generator instead of a hand written parser, so the notation is always the one
     * the rules produce.
     */
    fun findMove(state: GameState, text: String): Int? {
        val want = normalize(text)
        val moves = state.legalMoves()
        for (i in 0 until moves.size) {
            val m = moves.moves[i]
            if (normalize(san(state, m)) == want) return m
        }
        return null
    }
}

/**
 * Replays an opening line against the player. The trainer makes the opponent's book
 * moves; the player has to find their own. A move that is not in the book puts the
 * position "out of theory", which is reported with the move the book expected.
 */
class OpeningTrainer(val opening: Opening) {

    val state = GameState()
    val playerWhite: Boolean = opening.trainWhite

    var ply = 0
        private set
    var correct = 0
        private set
    var outOfTheory = false
        private set
    var missed: String? = null
        private set
    var lastCorrect: Boolean = true
        private set

    val moveCount: Int get() = opening.moves.size

    val playerTurn: Boolean get() = (ply % 2 == 0) == playerWhite

    val inBook: Boolean get() = !outOfTheory && ply < opening.moves.size

    val finished: Boolean get() = inBook.not() || ply >= opening.moves.size

    /** SAN of the move the book plays here, or null when the line is over. */
    fun expectedSan(): String? = if (inBook) opening.moves[ply] else null

    fun expectedNote(): String? = if (inBook) opening.notes.getOrNull(ply) else null

    fun expectedMove(): Int? = expectedSan()?.let { Openings.findMove(state, it) }

    /** Makes the opponent's book move. Returns the move, or 0 when it is the player's turn. */
    fun opponentMove(): Int {
        if (!inBook || playerTurn) return 0
        val m = Openings.findMove(state, opening.moves[ply]) ?: return 0
        state.makeMove(m)
        ply++
        return m
    }

    /**
     * Applies a move the player made. Returns true when it was the book move; a
     * different move is still played on the board and the line is marked out of theory.
     */
    fun playerMove(move: Int): Boolean {
        val book = expectedMove()
        val wasBook = book == move
        if (!wasBook) {
            missed = expectedSan()
            outOfTheory = true
        }
        state.makeMove(move)
        ply++
        lastCorrect = wasBook
        if (wasBook) correct++
        return wasBook
    }

    fun reset() {
        state.setupStart()
        ply = 0
        correct = 0
        outOfTheory = false
        missed = null
        lastCorrect = true
    }
}

/** Local progress per opening: the most player moves answered correctly in a row. */
object OpeningProgress {

    fun decode(text: String): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for (part in text.split(';')) {
            val kv = part.split(':')
            if (kv.size != 2) continue
            val n = kv[1].toIntOrNull() ?: continue
            out[kv[0]] = n
        }
        return out
    }

    fun encode(progress: Map<String, Int>): String =
        progress.entries.joinToString(";") { "${it.key}:${it.value}" }

    fun record(progress: Map<String, Int>, id: String, correct: Int): Map<String, Int> {
        val out = LinkedHashMap(progress)
        val old = out[id] ?: 0
        if (correct > old) out[id] = correct
        return out
    }

    /** A line counts as learned when every player move in it has been found. */
    fun learned(progress: Map<String, Int>, opening: Opening): Boolean {
        val playerMoves = opening.moves.indices.count { (it % 2 == 0) == opening.trainWhite }
        return (progress[opening.id] ?: 0) >= playerMoves
    }
}
