package com.gambit.chess.ui

/**
 * The player's own notes over a position: square highlights — 1 is a plan in green, 2 is
 * a threat in red — and arrows between squares. Marks are not part of the game: a move,
 * an undo or a reset never touches them, and only [clear] wipes them. The drawing and the
 * touch handling stay in the boards, so this can be tested on the JVM like the rules.
 */
class BoardMarks {

    /** One value per square: 0 nothing, 1 plan, 2 threat. */
    val cells = IntArray(64)

    private val arrows = ArrayList<Int>()

    /** How many arrows are drawn. */
    val arrowCount: Int get() = arrows.size / 2

    fun arrowFrom(index: Int): Int = arrows[index * 2]
    fun arrowTo(index: Int): Int = arrows[index * 2 + 1]

    /** Nothing, a plan or a threat on [square]; 0 when the square is off the board. */
    fun cell(square: Int): Int = if (square in 0..63) cells[square] else 0

    /** Cycles the square: nothing, plan, threat, nothing. Returns the new value. */
    fun toggleSquare(square: Int): Int {
        if (square !in 0..63) return 0
        val next = (cells[square] + 1) % 3
        cells[square] = next
        return next
    }

    /** Adds the arrow, or removes it when it is already there. True when it was added. */
    fun toggleArrow(from: Int, to: Int): Boolean {
        if (from !in 0..63 || to !in 0..63 || from == to) return false
        for (i in 0 until arrowCount) {
            if (arrowFrom(i) == from && arrowTo(i) == to) {
                arrows.removeAt(i * 2 + 1)
                arrows.removeAt(i * 2)
                return false
            }
        }
        arrows.add(from)
        arrows.add(to)
        return true
    }

    /** True while there is nothing at all drawn on the board. */
    fun isEmpty(): Boolean = arrowCount == 0 && cells.all { it == 0 }

    fun clear() {
        cells.fill(0)
        arrows.clear()
    }

    fun cellsCopy(): IntArray = cells.copyOf()

    fun arrowsCopy(): IntArray = IntArray(arrows.size) { arrows[it] }
}
