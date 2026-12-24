package com.gambit.chess.game

/** The compact facts shown on the result card once a game is over. */
data class GameSummary(
    val moves: Int,
    val captures: Int,
    val whiteChecks: Int,
    val blackChecks: Int,
    val timed: Boolean,
    val whiteLongestThinkMs: Long,
    val blackLongestThinkMs: Long,
    val whiteTimeUsedMs: Long,
    val blackTimeUsedMs: Long
)

/**
 * Computes the post-game summary by replaying the finished game's moves: moves played,
 * captures made, the checks each side gave and, when a clock was on, the longest think and
 * the total time each side spent on its moves. Read only: it never touches the result, the
 * saved game or the review.
 */
fun summarizeGame(
    moves: List<Int>,
    thinkMs: List<Long>,
    timed: Boolean,
    pendingThinkColor: Int = -1,
    pendingThinkMs: Long = 0L
): GameSummary {
    val state = GameState()
    var played = 0
    var captures = 0
    var whiteChecks = 0
    var blackChecks = 0
    var whiteLongest = 0L
    var blackLongest = 0L
    var whiteUsed = 0L
    var blackUsed = 0L

    for (i in moves.indices) {
        val move = moves[i]
        if (!state.isLegal(move)) break
        val mover = state.side
        val capture = state.board[Mv.to(move)] != EMPTY || Mv.flag(move) == Mv.EN_PASSANT
        state.makeMove(move)
        played++
        if (capture) captures++
        if (state.inCheck(state.side)) {
            if (mover == WHITE) whiteChecks++ else blackChecks++
        }
        val think = thinkMs.getOrElse(i) { 0L }.coerceAtLeast(0L)
        if (mover == WHITE) {
            whiteUsed += think
            if (think > whiteLongest) whiteLongest = think
        } else {
            blackUsed += think
            if (think > blackLongest) blackLongest = think
        }
    }

    // A game can end on the opponent's turn without a move (a flag or a resignation):
    // that unfinished turn still counts towards its side's time used and longest think.
    val pending = pendingThinkMs.coerceAtLeast(0L)
    if (timed && pending > 0L) {
        if (pendingThinkColor == WHITE) {
            whiteUsed += pending
            if (pending > whiteLongest) whiteLongest = pending
        } else if (pendingThinkColor == BLACK) {
            blackUsed += pending
            if (pending > blackLongest) blackLongest = pending
        }
    }

    return GameSummary(
        moves = played,
        captures = captures,
        whiteChecks = whiteChecks,
        blackChecks = blackChecks,
        timed = timed,
        whiteLongestThinkMs = if (timed) whiteLongest else 0L,
        blackLongestThinkMs = if (timed) blackLongest else 0L,
        whiteTimeUsedMs = if (timed) whiteUsed else 0L,
        blackTimeUsedMs = if (timed) blackUsed else 0L
    )
}
