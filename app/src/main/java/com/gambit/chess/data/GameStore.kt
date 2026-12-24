package com.gambit.chess.data

import android.content.Context
import com.gambit.chess.game.Difficulty
import com.gambit.chess.game.TimeControl
import com.gambit.chess.game.WHITE
import com.gambit.chess.gl.QualityRules
import com.gambit.chess.ui.Material
import java.util.Calendar

/** Local calendar day number: changes at local midnight, not at UTC midnight. */
fun localEpochDay(now: Long = System.currentTimeMillis()): Long {
    val offset = Calendar.getInstance().timeZone.getOffset(now)
    return (now + offset) / 86_400_000L
}

/**
 * Everything the app keeps on the device: the game library, the counters shown on the
 * home screen, the puzzle streak and the small preferences (theme, piece style, the
 * last chosen game options). Plain SharedPreferences, no database, no network.
 */
class GameStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("gambit", Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- library

    fun library(): List<ArchivedGame> = ArchiveCodec.decode(prefs.getString(KEY_LIBRARY, "") ?: "")

    fun find(id: Long): ArchivedGame? = library().firstOrNull { it.id == id }

    fun save(game: ArchivedGame) {
        val rest = library().filter { it.id != game.id }
        val next = (listOf(game) + rest).sortedByDescending { it.savedAt }
        prefs.edit().putString(KEY_LIBRARY, ArchiveCodec.encode(next)).apply()
    }

    fun delete(id: Long) {
        val next = library().filter { it.id != id }
        prefs.edit().putString(KEY_LIBRARY, ArchiveCodec.encode(next)).apply()
    }

    // ---------------------------------------------------------------- stats

    fun stats(): Stats = Stats(
        games = prefs.getInt(KEY_GAMES, 0),
        wins = prefs.getInt(KEY_WINS, 0),
        losses = prefs.getInt(KEY_LOSSES, 0),
        draws = prefs.getInt(KEY_DRAWS, 0)
    )

    /** Counts a finished game. Only games against the computer count as wins and losses. */
    fun recordFinished(result: String, humanColor: Int, aiGame: Boolean) {
        val edit = prefs.edit()
        edit.putInt(KEY_GAMES, prefs.getInt(KEY_GAMES, 0) + 1)
        if (aiGame) {
            when {
                result == "1/2-1/2" -> edit.putInt(KEY_DRAWS, prefs.getInt(KEY_DRAWS, 0) + 1)
                result == "1-0" && humanColor == WHITE -> edit.putInt(KEY_WINS, prefs.getInt(KEY_WINS, 0) + 1)
                result == "0-1" && humanColor != WHITE -> edit.putInt(KEY_WINS, prefs.getInt(KEY_WINS, 0) + 1)
                result == "1-0" || result == "0-1" -> edit.putInt(KEY_LOSSES, prefs.getInt(KEY_LOSSES, 0) + 1)
            }
        }
        edit.apply()
    }

    // ---------------------------------------------------------------- puzzles

    fun puzzleState(): PuzzleState = PuzzleState(
        streak = prefs.getInt(KEY_PUZZLE_STREAK, 0),
        best = prefs.getInt(KEY_PUZZLE_BEST, 0),
        solved = prefs.getInt(KEY_PUZZLE_SOLVED, 0),
        lastSolvedDay = prefs.getLong(KEY_PUZZLE_DAY, -1L)
    )

    fun savePuzzleState(state: PuzzleState) {
        prefs.edit()
            .putInt(KEY_PUZZLE_STREAK, state.streak)
            .putInt(KEY_PUZZLE_BEST, state.best)
            .putInt(KEY_PUZZLE_SOLVED, state.solved)
            .putLong(KEY_PUZZLE_DAY, state.lastSolvedDay)
            .apply()
    }

    /** The local calendar days whose puzzle was solved; never leaves the device. */
    fun solvedPuzzleDays(): Set<Long> {
        val days = HashSet<Long>()
        val raw = prefs.getString(KEY_PUZZLE_DAYS, "") ?: ""
        for (part in raw.split(',')) {
            val day = part.toLongOrNull() ?: continue
            days.add(day)
        }
        val legacy = puzzleState().lastSolvedDay
        if (legacy >= 0L) days.add(legacy)
        return days
    }

    /** Adds one solved day to the local archive log. */
    fun recordPuzzleDaySolved(day: Long) {
        if (day < 0L) return
        val days = HashSet<Long>()
        val raw = prefs.getString(KEY_PUZZLE_DAYS, "") ?: ""
        for (part in raw.split(',')) {
            val saved = part.toLongOrNull() ?: continue
            days.add(saved)
        }
        days.add(day)
        prefs.edit().putString(KEY_PUZZLE_DAYS, days.sorted().joinToString(",")).apply()
    }

    // ---------------------------------------------------------------- preferences

    /** The palette of the board: index 1 is the natural wooden Walnut & sand board. */
    var boardTheme: Int
        get() = prefs.getInt(KEY_BOARD_THEME, 1)
        set(value) = prefs.edit().putInt(KEY_BOARD_THEME, value).apply()

    var pieceStyle: Int
        get() = prefs.getInt(KEY_PIECE_STYLE, 0)
        set(value) = prefs.edit().putInt(KEY_PIECE_STYLE, value).apply()

    /** Whether the game screen shows the 3D board instead of the 2D one. */
    var board3d: Boolean
        get() = prefs.getBoolean(KEY_BOARD_3D, false)
        set(value) = prefs.edit().putBoolean(KEY_BOARD_3D, value).apply()

    /** The finish of the board: an index into [Material.ALL]. */
    var boardMaterial: Int
        get() = prefs.getInt(KEY_BOARD_MATERIAL, Material.WOOD.ordinal)
        set(value) = prefs.edit().putInt(KEY_BOARD_MATERIAL, value).apply()

    /** The finish of the pieces: an index into [Material.ALL]; natural wood by default. */
    var pieceMaterial: Int
        get() = prefs.getInt(KEY_PIECE_MATERIAL, Material.WOOD.ordinal)
        set(value) = prefs.edit().putInt(KEY_PIECE_MATERIAL, value).apply()

    /**
     * The graphics quality setting: "auto", or the key of one of the quality profiles.
     * "auto" lets the device decide from its GPU, cores and screen.
     */
    var quality: String
        get() = prefs.getString(KEY_QUALITY, QualityRules.AUTO) ?: QualityRules.AUTO
        set(value) = prefs.edit().putString(KEY_QUALITY, value).apply()

    /** Whether the game plays the move, capture, check and end tones. */
    var sound: Boolean
        get() = prefs.getBoolean(KEY_SOUND, true)
        set(value) = prefs.edit().putBoolean(KEY_SOUND, value).apply()

    /** Whether a move or a capture buzzes the phone. */
    var haptics: Boolean
        get() = prefs.getBoolean(KEY_HAPTICS, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTICS, value).apply()

    /** Whether the 2D board draws the file and rank letters along its edge. */
    var coordinates: Boolean
        get() = prefs.getBoolean(KEY_COORDINATES, true)
        set(value) = prefs.edit().putBoolean(KEY_COORDINATES, value).apply()

    var timeControlKey: String
        get() = prefs.getString(KEY_TIME_CONTROL, TimeControl.BLITZ.key) ?: TimeControl.BLITZ.key
        set(value) = prefs.edit().putString(KEY_TIME_CONTROL, value).apply()

    /** The last minutes per side chosen for the Custom time control. */
    var customMinutes: Int
        get() = prefs.getInt(KEY_CUSTOM_MINUTES, 5)
            .coerceIn(TimeControl.MIN_MINUTES, TimeControl.MAX_MINUTES)
        set(value) = prefs.edit()
            .putInt(KEY_CUSTOM_MINUTES, value.coerceIn(TimeControl.MIN_MINUTES, TimeControl.MAX_MINUTES))
            .apply()

    /** The last increment in seconds chosen for the Custom time control. */
    var customIncrement: Int
        get() = prefs.getInt(KEY_CUSTOM_INCREMENT, 0)
            .coerceIn(TimeControl.MIN_INCREMENT, TimeControl.MAX_INCREMENT)
        set(value) = prefs.edit()
            .putInt(KEY_CUSTOM_INCREMENT, value.coerceIn(TimeControl.MIN_INCREMENT, TimeControl.MAX_INCREMENT))
            .apply()

    var difficultyName: String
        get() = prefs.getString(KEY_DIFFICULTY, Difficulty.MEDIUM.name) ?: Difficulty.MEDIUM.name
        set(value) = prefs.edit().putString(KEY_DIFFICULTY, value).apply()

    var vsComputer: Boolean
        get() = prefs.getBoolean(KEY_VS_COMPUTER, true)
        set(value) = prefs.edit().putBoolean(KEY_VS_COMPUTER, value).apply()

    var humanColor: Int
        get() = prefs.getInt(KEY_HUMAN_COLOR, WHITE)
        set(value) = prefs.edit().putInt(KEY_HUMAN_COLOR, value).apply()

    companion object {
        private const val KEY_LIBRARY = "library"
        private const val KEY_GAMES = "games"
        private const val KEY_WINS = "wins"
        private const val KEY_LOSSES = "losses"
        private const val KEY_DRAWS = "draws"
        private const val KEY_PUZZLE_STREAK = "puzzle_streak"
        private const val KEY_PUZZLE_BEST = "puzzle_best"
        private const val KEY_PUZZLE_SOLVED = "puzzle_solved"
        private const val KEY_PUZZLE_DAY = "puzzle_day"
        private const val KEY_PUZZLE_DAYS = "puzzle_days"
        private const val KEY_BOARD_THEME = "board_theme"
        private const val KEY_PIECE_STYLE = "piece_style"
        private const val KEY_BOARD_3D = "board_3d"
        private const val KEY_BOARD_MATERIAL = "board_material"
        private const val KEY_PIECE_MATERIAL = "piece_material"
        private const val KEY_QUALITY = "quality"
        private const val KEY_SOUND = "sound"
        private const val KEY_HAPTICS = "haptics"
        private const val KEY_COORDINATES = "coordinates"
        private const val KEY_TIME_CONTROL = "time_control"
        private const val KEY_CUSTOM_MINUTES = "custom_minutes"
        private const val KEY_CUSTOM_INCREMENT = "custom_increment"
        private const val KEY_DIFFICULTY = "difficulty"
        private const val KEY_VS_COMPUTER = "vs_computer"
        private const val KEY_HUMAN_COLOR = "human_color"
    }
}
