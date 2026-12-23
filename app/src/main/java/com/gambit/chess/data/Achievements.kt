package com.gambit.chess.data

import com.gambit.chess.game.Difficulty

/** One thing the player can earn, with its condition written in one line. */
enum class Achievement(
    val id: String,
    val title: String,
    val condition: String
) {
    FIRST_WIN("first-win", "First win", "Beat the computer once"),
    HARD_WIN("hard-win", "Hard win", "Beat the engine on Hard"),
    QUICK_MATE("quick-mate", "Quick mate", "Mate the computer within ten moves"),
    WEEK_STREAK("week-streak", "Seven days", "Keep a seven-day puzzle streak"),
    HUNDRED_PUZZLES("hundred-puzzles", "Hundred puzzles", "Solve a hundred puzzles"),
    LINE_LEARNED("line-learned", "Opening learned", "Learn every move of an opening line");

    companion object {
        val ALL: List<Achievement> = entries.toList()

        fun byId(id: String): Achievement? = ALL.firstOrNull { it.id == id }
    }
}

/** What a finished game says about the player: the facts the achievements are read from. */
class GameFacts(
    val aiGame: Boolean,
    val won: Boolean,
    val difficulty: String,
    val mate: Boolean,
    val playerMoves: Int
)

/**
 * The rules that say which achievements a result earns. Nothing counts guesses: every one
 * of them is read from what the app already recorded about the game, the puzzles or the
 * openings.
 */
object Achievements {

    fun fromGame(facts: GameFacts): List<String> {
        val earned = ArrayList<String>()
        if (!facts.aiGame) return earned
        if (facts.won) {
            earned.add(Achievement.FIRST_WIN.id)
            if (facts.difficulty == Difficulty.HARD.title) earned.add(Achievement.HARD_WIN.id)
        }
        if (facts.mate && facts.won && facts.playerMoves in 1..10) {
            earned.add(Achievement.QUICK_MATE.id)
        }
        return earned
    }

    fun fromPuzzles(state: PuzzleState): List<String> {
        val earned = ArrayList<String>()
        if (state.best >= 7) earned.add(Achievement.WEEK_STREAK.id)
        if (state.solved >= 100) earned.add(Achievement.HUNDRED_PUZZLES.id)
        return earned
    }

    fun fromOpenings(progress: Map<String, Int>): List<String> {
        val earned = ArrayList<String>()
        for (opening in Openings.ALL) {
            if (OpeningProgress.learned(progress, opening)) {
                earned.add(Achievement.LINE_LEARNED.id)
                break
            }
        }
        return earned
    }

    /** How many of the player's own moves a game of [plies] plies gave them. */
    fun playerMoves(plies: Int, playerWhite: Boolean): Int =
        if (playerWhite) (plies + 1) / 2 else plies / 2
}

/** The achievements earned and the day each one was earned. */
object AchievementLog {

    private const val SEP = ';'
    private const val PAIR = ':'

    fun decode(text: String): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        for (part in text.split(SEP)) {
            val kv = part.split(PAIR)
            if (kv.size != 2) continue
            val at = kv[1].toLongOrNull() ?: continue
            out[kv[0]] = at
        }
        return out
    }

    fun encode(earned: Map<String, Long>): String =
        earned.entries.joinToString(SEP.toString()) { "${it.key}$PAIR${it.value}" }

    /** Adds the ids that are not there yet; one already earned keeps its own date. */
    fun award(earned: Map<String, Long>, ids: List<String>, at: Long): Map<String, Long> {
        val out = LinkedHashMap(earned)
        for (id in ids) {
            if (!out.containsKey(id)) out[id] = at
        }
        return out
    }
}
