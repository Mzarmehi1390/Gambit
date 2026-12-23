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

    /** Asks for a repaint: the next frame of the canvas, or the next frame of the scene. */
    fun refresh()
}
