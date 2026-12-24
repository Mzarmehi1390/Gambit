package com.gambit.chess.data

/** One game that was played or abandoned, kept on the device. */
data class ArchivedGame(
    val id: Long,
    val moves: IntArray,
    val pgn: String,
    val result: String,
    val title: String,
    val detail: String,
    val mode: String,
    val difficulty: String,
    val humanColor: Int,
    val savedAt: Long,
    val finished: Boolean,
    val timeControl: String = "casual",
    /** Remaining milliseconds for White and for Black when saved, or -1 when none was stored. */
    val whiteMs: Long = -1L,
    val blackMs: Long = -1L,
    /** The FEN of a custom starting position, or empty for the standard start. */
    val startFen: String = ""
) {
    /** A game that was left in the middle can be picked up again. */
    val resumable: Boolean get() = !finished && moves.isNotEmpty()

    val isAi: Boolean get() = mode == "ai"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ArchivedGame) return false
        return id == other.id && moves.contentEquals(other.moves) && pgn == other.pgn
    }

    override fun hashCode(): Int {
        var h = id.hashCode()
        h = 31 * h + moves.contentHashCode()
        h = 31 * h + pgn.hashCode()
        return h
    }
}

/**
 * Plain-text codec for the library. Fields are tab separated, records are newline
 * separated and both separators are escaped inside the text fields, so a PGN with
 * newlines and tabs survives a round trip.
 */
object ArchiveCodec {

    private const val FIELD = '\t'
    private const val RECORD = '\n'

    fun encode(games: List<ArchivedGame>): String {
        val sb = StringBuilder()
        for (g in games) {
            sb.append(g.id.toString()).append(FIELD)
            sb.append(g.moves.joinToString(",")).append(FIELD)
            sb.append(escape(g.pgn)).append(FIELD)
            sb.append(escape(g.result)).append(FIELD)
            sb.append(escape(g.title)).append(FIELD)
            sb.append(escape(g.detail)).append(FIELD)
            sb.append(escape(g.mode)).append(FIELD)
            sb.append(escape(g.difficulty)).append(FIELD)
            sb.append(g.humanColor.toString()).append(FIELD)
            sb.append(g.savedAt.toString()).append(FIELD)
            sb.append(if (g.finished) "1" else "0").append(FIELD)
            sb.append(escape(g.timeControl)).append(FIELD)
            sb.append(g.whiteMs.toString()).append(FIELD)
            sb.append(g.blackMs.toString()).append(FIELD)
            sb.append(escape(g.startFen))
            sb.append(RECORD)
        }
        return sb.toString()
    }

    fun decode(text: String): List<ArchivedGame> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<ArchivedGame>()
        for (line in text.split(RECORD)) {
            if (line.isEmpty()) continue
            val f = line.split(FIELD)
            if (f.size < 11) continue
            val moves = f[1].split(',')
                .filter { it.isNotEmpty() }
                .mapNotNull { it.toIntOrNull() }
                .toIntArray()
            out.add(
                ArchivedGame(
                    id = f[0].toLongOrNull() ?: continue,
                    moves = moves,
                    pgn = unescape(f[2]),
                    result = unescape(f[3]),
                    title = unescape(f[4]),
                    detail = unescape(f[5]),
                    mode = unescape(f[6]),
                    difficulty = unescape(f[7]),
                    humanColor = f[8].toIntOrNull() ?: 0,
                    savedAt = f[9].toLongOrNull() ?: 0L,
                    finished = f[10] == "1",
                    timeControl = if (f.size > 11) unescape(f[11]) else "casual",
                    whiteMs = if (f.size > 12) f[12].toLongOrNull() ?: -1L else -1L,
                    blackMs = if (f.size > 13) f[13].toLongOrNull() ?: -1L else -1L,
                    startFen = if (f.size > 14) unescape(f[14]) else ""
                )
            )
        }
        return out
    }

    private fun escape(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (c in s) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\t' -> sb.append("\\t")
                '\r' -> sb.append("\\r")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun unescape(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    'r' -> sb.append('\r')
                    '\\' -> sb.append('\\')
                    else -> sb.append(s[i + 1])
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}

/** Counters shown on the home screen. All offline, all local. */
data class Stats(
    val games: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0
) {
    /** Finished games against the computer: the only ones with a win and a loss. */
    val rated: Int get() = wins + losses + draws

    val winRate: Int get() = if (rated == 0) 0 else wins * 100 / rated
}
