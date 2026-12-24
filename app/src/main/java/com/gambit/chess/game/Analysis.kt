package com.gambit.chess.game

/** How a move compares with the best move the engine found in the same position. */
enum class Verdict(val label: String) {
    BEST("Best"),
    GOOD("Good"),
    INACCURACY("Inaccuracy"),
    MISTAKE("Mistake"),
    BLUNDER("Blunder")
}

data class ReviewedMove(
    val ply: Int,
    val move: Int,
    val san: String,
    val verdict: Verdict,
    /** Centipawns given up against the best move in the position. */
    val loss: Int,
    /** Evaluation of the position before the move, White's point of view. */
    val evalBefore: Int,
    /** Evaluation after the move, White's point of view. */
    val evalAfter: Int,
    val bestMove: Int,
    val bestSan: String
) {
    val isWhiteMove: Boolean get() = ply % 2 == 0
    val moveNumber: Int get() = ply / 2 + 1
}

data class GameReview(val moves: List<ReviewedMove>) {

    fun count(verdict: Verdict): Int = moves.count { it.verdict == verdict }

    fun count(verdict: Verdict, forWhite: Boolean): Int =
        moves.count { it.verdict == verdict && it.isWhiteMove == forWhite }

    val whiteMoves: Int get() = moves.count { it.isWhiteMove }
    val blackMoves: Int get() = moves.count { !it.isWhiteMove }

    /**
     * A single number per side: the share of moves that were not mistakes, weighted
     * 100 for a good move down to 0 for a blunder. It is a local, honest progress
     * signal, not a rating prediction.
     */
    fun accuracy(forWhite: Boolean): Int {
        var total = 0
        var n = 0
        for (m in moves) {
            if (m.isWhiteMove != forWhite) continue
            total += when (m.verdict) {
                Verdict.BEST -> 100
                Verdict.GOOD -> 92
                Verdict.INACCURACY -> 72
                Verdict.MISTAKE -> 45
                Verdict.BLUNDER -> 15
            }
            n++
        }
        return if (n == 0) 0 else total / n
    }
}

/**
 * Game review: replays the moves, evaluates every position with the same search the
 * engine plays with, and classifies each move by how much it gave up against the best
 * one. Everything here is deterministic, so a review of the same game is always the same.
 */
object Analysis {

    const val REVIEW_DEPTH = 2
    private const val REVIEW_BUDGET_MS = 400L

    /** Displayed evaluation once a mate is on the board. */
    const val MATE_DISPLAY = 60_000

    /** Thresholds, in centipawns lost against the best move. */
    private const val GOOD_LIMIT = 25
    private const val INACCURACY_LIMIT = 80
    private const val MISTAKE_LIMIT = 250

    fun staticEval(pos: GameState): Int = Engine(Difficulty.MEDIUM).staticEval(pos)

    /** The engine's choice at the review depth for the given position. */
    fun bestMove(pos: GameState): Int =
        Engine(Difficulty.MEDIUM).search(pos, REVIEW_DEPTH, REVIEW_BUDGET_MS).move

    fun verdictFor(loss: Int): Verdict = when {
        loss <= GOOD_LIMIT -> Verdict.GOOD
        loss <= INACCURACY_LIMIT -> Verdict.INACCURACY
        loss <= MISTAKE_LIMIT -> Verdict.MISTAKE
        else -> Verdict.BLUNDER
    }

    /**
     * Returns null when [cancelled] became true part way through, so a review can be
     * abandoned without leaving a half-finished result behind.
     */
    fun review(
        moves: List<Int>,
        progress: (Int) -> Unit = {},
        cancelled: () -> Boolean = { false },
        startFen: String = ""
    ): GameReview? {
        val engine = Engine(Difficulty.MEDIUM, cancelCheck = { cancelled() })
        val state = GameState()
        if (startFen.isNotEmpty()) state.setFen(startFen)
        val out = ArrayList<ReviewedMove>(moves.size)

        for (i in moves.indices) {
            if (cancelled()) return null
            val move = moves[i]
            if (!state.isLegal(move)) break

            val side = state.side
            val scores = engine.rootScores(state, REVIEW_DEPTH, REVIEW_BUDGET_MS)
            if (cancelled()) return null
            var best: ScoredMove? = null
            var played: ScoredMove? = null
            for (s in scores) {
                if (best == null || s.score > best.score) best = s
                if (s.move == move) played = s
            }

            val playedSan = san(state, move)
            val bestMove = if (best != null && played != null) best.move else move
            val bestSan = if (best != null && played != null) san(state, bestMove) else playedSan

            val scoreForMover = played?.score
            val bestForMover = best?.score
            val loss: Int
            val verdict: Verdict
            if (scoreForMover == null || bestForMover == null) {
                // The search ran out of time before this move was scored: do not invent
                // a verdict, keep the move in the list as a plain good move.
                loss = 0
                verdict = Verdict.GOOD
            } else {
                loss = (bestForMover - scoreForMover).coerceAtLeast(0)
                verdict = if (bestMove == move) Verdict.BEST else verdictFor(loss)
            }

            val before: Int
            val after: Int
            if (bestForMover != null && scoreForMover != null) {
                before = if (side == WHITE) bestForMover else -bestForMover
                after = if (side == WHITE) scoreForMover else -scoreForMover
            } else {
                // Out of time before the position was scored: fall back to the static
                // evaluation so the bar still points at the right side.
                val white = engine.staticEval(state)
                before = white
                after = white
            }

            // Two things a two-ply search cannot rank on its own: a move that ends the
            // game is the best move there is, and a move that allows a mate in one is a
            // blunder however good the evaluation looked before it.
            val probe = state.clone()
            probe.makeMove(move)
            val deliveredMate = probe.inCheck(probe.side) && !probe.hasLegalMove()
            val allowedMate = !deliveredMate && probe.hasLegalMove() && hasMateInOne(probe)

            val finalVerdict = when {
                deliveredMate -> Verdict.BEST
                allowedMate -> Verdict.BLUNDER
                else -> verdict
            }
            val finalLoss = when {
                deliveredMate -> 0
                allowedMate -> maxOf(loss, 600)
                else -> loss
            }
            val finalAfter = when {
                deliveredMate -> if (side == WHITE) MATE_DISPLAY else -MATE_DISPLAY
                allowedMate -> if (side == WHITE) -MATE_DISPLAY else MATE_DISPLAY
                else -> after
            }

            out.add(
                ReviewedMove(
                    ply = i,
                    move = move,
                    san = playedSan,
                    verdict = finalVerdict,
                    loss = finalLoss,
                    evalBefore = before,
                    evalAfter = finalAfter,
                    bestMove = bestMove,
                    bestSan = bestSan
                )
            )

            state.makeMove(move)
            progress(i + 1)
        }
        return GameReview(out)
    }

    /** Does the side to move have a move that checkmates right away? */
    fun hasMateInOne(state: GameState): Boolean {
        val moves = state.legalMoves()
        for (i in 0 until moves.size) {
            val m = moves.moves[i]
            state.makeMove(m)
            val mate = state.inCheck(state.side) && !state.hasLegalMove()
            state.unmakeMove()
            if (mate) return true
        }
        return false
    }

    /** Replays a list of moves from the start position (or [startFen]), returning the position. */
    fun replay(moves: List<Int>, startFen: String = ""): GameState {
        val state = GameState()
        if (startFen.isNotEmpty()) state.setFen(startFen)
        for (m in moves) {
            if (!state.isLegal(m)) break
            state.makeMove(m)
        }
        return state
    }

    /**
     * Win probability for White from a centipawn evaluation: a logistic curve, the same
     * idea as the lichess/Stockfish "win%" display. Used by the evaluation bar.
     */
    fun winPercent(evalWhite: Int): Int {
        if (evalWhite >= MATE_FLOOR) return 100
        if (evalWhite <= -MATE_FLOOR) return 0
        val cp = evalWhite.coerceIn(-2000, 2000).toDouble()
        val p = 1.0 / (1.0 + Math.exp(-0.00368208 * cp))
        return (p * 100.0 + 0.5).toInt().coerceIn(0, 100)
    }

    private const val MATE_FLOOR = 50_000
}
