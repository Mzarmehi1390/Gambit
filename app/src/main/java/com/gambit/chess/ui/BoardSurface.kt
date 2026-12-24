package com.gambit.chess.ui

import com.gambit.chess.game.GameState

/**
 * What the game screen needs from a board. Two views implement it: the 2D canvas board
 * and the OpenGL ES board. Neither owns the game — both read the same [GameState], so
 * switching the view can never change the position, the clocks or the engine.
 */
interface BoardSurface {
    var state: GameState?
    var flipped: Boolean
    var interactive: Boolean
    var theme: BoardTheme
    var boardMaterial: Material
    var onMove: ((Int) -> Unit)?

    fun setLastMove(from: Int, to: Int)
    fun clearLastMove()
    fun showHint(move: Int, durationMs: Long = 2600L)
    fun clearHint()
    fun animateMove(from: Int, to: Int)
    fun cancelAnimation()

    /**
     * The player's own notes over the board: square highlights (0 none, 1 plan, 2 threat)
     * and arrows as from/to pairs. Boards that do not draw marks ignore them.
     */
    fun setMarks(cells: IntArray, arrows: IntArray) {}

    /**
     * Turns mark input on or off. While it is on, a tap calls [onSquare] and a drag calls
     * [onArrow] instead of moving a piece. Boards that do not handle marks ignore it.
     */
    fun setMarkMode(on: Boolean, onSquare: (Int) -> Unit, onArrow: (Int, Int) -> Unit) {}

    /**
     * The engine's best move for the position on the board: an accent arrow with a soft
     * highlight on its squares, drawn apart from the player's marks. Pass negative squares
     * to hide it. Boards that do not draw it ignore the call.
     */
    fun setBestMove(from: Int, to: Int) {}

    /** Asks for a repaint: the next frame of the canvas, or the next frame of the scene. */
    fun refresh()
}
