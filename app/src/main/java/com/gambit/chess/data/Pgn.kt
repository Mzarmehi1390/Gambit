package com.gambit.chess.data

import com.gambit.chess.game.GameState
import com.gambit.chess.game.san

/** The first game a PGN text holds: its names, its result and its moves in SAN. */
class PgnGame(
    val white: String,
    val black: String,
    val result: String,
    val moves: List<String>,
    val startFen: String = ""
)

/** What reading a PGN text gave back. */
sealed class PgnRead {
    class Ok(val game: PgnGame) : PgnRead()
    class Failed(val why: String) : PgnRead()
}

/** The moves replayed from the start position, or the SAN token that did not fit. */
class PgnReplay(val moves: List<Int>, val failed: String?)

/**
 * Reads the first game of a PGN text. Tag pairs are taken when they are there, comments in
 * braces, variations in parentheses and semicolon comments are dropped, and the moves are
 * kept as they were written so the caller can replay them one by one. Nothing here guesses
 * a move: the replay says which token it could not play.
 */
object Pgn {

    private val RESULTS = setOf("1-0", "0-1", "1/2-1/2", "*")

    fun read(text: String): PgnRead {
        if (text.isBlank()) return PgnRead.Failed("The text is empty.")

        var white = ""
        var black = ""
        var result = ""
        var startFen = ""
        val body = StringBuilder()

        for (line in text.lines()) {
            val trimmed = line.trim()
            if (trimmed.length > 2 && trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.contains('"')) {
                val key = trimmed.substringAfter('[').substringBefore(' ').trim().lowercase()
                val value = trimmed.substringAfter('"').substringBeforeLast('"')
                when (key) {
                    "white" -> if (white.isEmpty()) white = value
                    "black" -> if (black.isEmpty()) black = value
                    "result" -> if (result.isEmpty()) result = value
                    "fen" -> if (startFen.isEmpty()) startFen = value
                }
                continue
            }
            body.append(line).append('\n')
        }

        val clean = strip(body.toString())
        val tokens = ArrayList<String>()

        for (raw in clean.split(' ', '\n', '\r', '\t')) {
            var token = raw.trim()
            if (token.isEmpty()) continue
            if (RESULTS.contains(token)) {
                if (result.isEmpty()) result = token
                break
            }
            if (token.startsWith("$")) continue
            if (token == "." || token == ".." || token == "...") continue

            // A move number may come alone ("12." or "12...") or glued to the move ("12.e4").
            val dot = token.indexOf('.')
            if (dot >= 0 && token.substring(0, dot).all { it.isDigit() }) {
                token = token.substring(token.lastIndexOf('.') + 1)
                if (token.isEmpty()) continue
            }
            tokens.add(token)
        }

        if (tokens.isEmpty()) return PgnRead.Failed("No moves were found in the text.")
        return PgnRead.Ok(PgnGame(white, black, result, tokens, startFen))
    }

    /**
     * Plays [tokens] from the start position (or from [startFen] when the PGN names a custom
     * position) through the rules engine. A token that is not a legal move stops the replay
     * and is named, so the import can report it.
     */
    fun replay(tokens: List<String>, startFen: String = ""): PgnReplay {
        val state = GameState()
        if (startFen.isNotBlank()) state.setFen(startFen)
        val moves = ArrayList<Int>(tokens.size)
        for (token in tokens) {
            val move = findMove(state, castling(token))
            if (move == null) return PgnReplay(moves, token)
            state.makeMove(move)
            moves.add(move)
        }
        return PgnReplay(moves, null)
    }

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

    /** Drops braces comments, parenthesised variations and semicolon comments. */
    private fun strip(text: String): String {
        val out = StringBuilder(text.length)
        var braces = 0
        var parens = 0
        var lineComment = false
        for (ch in text) {
            if (lineComment) {
                if (ch == '\n') {
                    lineComment = false
                    out.append(' ')
                }
                continue
            }
            when (ch) {
                '{' -> {
                    braces++
                    out.append(' ')
                }
                '}' -> {
                    if (braces > 0) braces--
                }
                '(' -> {
                    parens++
                    out.append(' ')
                }
                ')' -> {
                    if (parens > 0) parens--
                }
                ';' -> {
                    lineComment = true
                    out.append(' ')
                }
                else -> if (braces == 0 && parens == 0) out.append(ch)
            }
        }
        return out.toString()
    }

    /** Some PGN files write castling with zeros: "0-0" is the same as "O-O". */
    private fun castling(token: String): String {
        var onlyCastlingChars = token.isNotEmpty()
        for (ch in token) {
            if (ch != '0' && ch != 'O' && ch != '-' && ch != '+' && ch != '#' && ch != '!' && ch != '?') {
                onlyCastlingChars = false
                break
            }
        }
        if (!onlyCastlingChars || !token.contains('-')) return token
        return token.replace('0', 'O')
    }
}
