package com.gambit.chess

import android.view.HapticFeedbackConstants
import com.gambit.chess.audio.Note
import com.gambit.chess.audio.SoundEvent
import com.gambit.chess.audio.Sounds
import com.gambit.chess.audio.Tone
import com.gambit.chess.data.Achievement
import com.gambit.chess.data.AchievementLog
import com.gambit.chess.data.Achievements
import com.gambit.chess.data.ArchiveCodec
import com.gambit.chess.data.ArchivedGame
import com.gambit.chess.data.DrillGoal
import com.gambit.chess.data.EndgameProgress
import com.gambit.chess.data.EndgameRules
import com.gambit.chess.data.Endgames
import com.gambit.chess.data.GameFacts
import com.gambit.chess.data.OpeningProgress
import com.gambit.chess.data.OpeningTrainer
import com.gambit.chess.data.Openings
import com.gambit.chess.data.Pgn
import com.gambit.chess.data.PgnRead
import com.gambit.chess.data.PgnShare
import com.gambit.chess.data.PuzzleArchive
import com.gambit.chess.data.PuzzleGoal
import com.gambit.chess.data.PuzzleLog
import com.gambit.chess.data.PuzzleProgress
import com.gambit.chess.data.PuzzleRules
import com.gambit.chess.data.PuzzleState
import com.gambit.chess.data.Puzzles
import com.gambit.chess.game.Analysis
import com.gambit.chess.game.BISHOP
import com.gambit.chess.game.BLACK
import com.gambit.chess.game.Difficulty
import com.gambit.chess.game.Engine
import com.gambit.chess.game.GameClock
import com.gambit.chess.game.GameState
import com.gambit.chess.game.KING
import com.gambit.chess.game.KNIGHT
import com.gambit.chess.game.Mv
import com.gambit.chess.game.PAWN
import com.gambit.chess.game.QUEEN
import com.gambit.chess.game.ROOK
import com.gambit.chess.game.TimeControl
import com.gambit.chess.game.Verdict
import com.gambit.chess.game.WHITE
import com.gambit.chess.game.san
import com.gambit.chess.gl.BoardGeometry
import com.gambit.chess.gl.FrameBudget
import com.gambit.chess.gl.MeshData
import com.gambit.chess.gl.Motion
import com.gambit.chess.gl.Pieces
import com.gambit.chess.gl.Quality
import com.gambit.chess.gl.QualityRules
import com.gambit.chess.ui.BoardMarks
import com.gambit.chess.ui.Haptics
import com.gambit.chess.ui.Material
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class ChessRulesTest {

    private fun perft(state: GameState, depth: Int): Long {
        if (depth == 0) return 1L
        var nodes = 0L
        val moves = state.legalMoves()
        for (i in 0 until moves.size) {
            state.makeMove(moves.moves[i])
            nodes += perft(state, depth - 1)
            state.unmakeMove()
        }
        return nodes
    }

    private fun moves(game: GameState): List<Int> {
        val list = game.legalMoves()
        return (0 until list.size).map { list.moves[it] }
    }

    @Test
    fun startPositionHasTwentyMoves() {
        assertEquals(20L, moves(GameState()).size.toLong())
    }

    @Test
    fun perftMatchesKnownCounts() {
        val game = GameState()
        assertEquals(20L, perft(game, 1))
        assertEquals(400L, perft(game, 2))
        assertEquals(8902L, perft(game, 3))
    }

    @Test
    fun perftMatchesKiwipete() {
        val game = GameState()
        assertTrue(game.setFen("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1"))
        assertEquals(48L, perft(game, 1))
        assertEquals(2039L, perft(game, 2))
    }

    @Test
    fun kingSideCastlingMovesTheRook() {
        val game = GameState()
        assertTrue(game.setFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1"))
        val castle = moves(game).firstOrNull { Mv.flag(it) == Mv.CASTLE_K }
        assertNotNull("king side castling should be legal", castle)
        game.makeMove(castle!!)
        assertEquals(KING or WHITE, game.board[6])
        assertEquals(ROOK or WHITE, game.board[5])
        assertEquals(0, game.board[4])
        assertEquals(0, game.board[7])
    }

    @Test
    fun castlingIsForbiddenThroughCheck() {
        val game = GameState()
        assertTrue(game.setFen("4kr2/8/8/8/8/8/8/R3K2R w KQ - 0 1"))
        val canCastle = moves(game).any { Mv.flag(it) == Mv.CASTLE_K }
        assertFalse("castling through an attacked square must be illegal", canCastle)
    }

    @Test
    fun enPassantCaptureRemovesThePawn() {
        val game = GameState()
        assertTrue(game.setFen("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1"))
        val ep = moves(game).firstOrNull { Mv.flag(it) == Mv.EN_PASSANT }
        assertNotNull("en passant should be available", ep)
        game.makeMove(ep!!)
        assertEquals(0, game.board[35])
        assertEquals(PAWN or WHITE, game.board[43])
        assertEquals(0, game.board[36])
    }

    @Test
    fun promotionCreatesAQueen() {
        val game = GameState()
        assertTrue(game.setFen("8/P6k/8/8/8/8/7K/8 w - - 0 1"))
        val promo = moves(game).firstOrNull { Mv.promo(it) == QUEEN }
        assertNotNull(promo)
        game.makeMove(promo!!)
        assertEquals(QUEEN or WHITE, game.board[56])
    }

    @Test
    fun checkmateIsDetected() {
        val game = GameState()
        assertTrue(game.setFen("rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3"))
        assertTrue(game.inCheck(WHITE))
        assertFalse(game.hasLegalMove())
    }

    @Test
    fun stalemateHasNoLegalMovesButNoCheck() {
        val game = GameState()
        assertTrue(game.setFen("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1"))
        assertFalse(game.inCheck(BLACK))
        assertFalse(game.hasLegalMove())
    }

    @Test
    fun insufficientMaterialIsRecognised() {
        val kingOnly = GameState()
        assertTrue(kingOnly.setFen("4k3/8/8/8/8/8/8/4K3 w - - 0 1"))
        assertTrue(kingOnly.insufficientMaterial())

        val knight = GameState()
        assertTrue(knight.setFen("4k3/8/8/8/8/8/8/4KN2 w - - 0 1"))
        assertTrue(knight.insufficientMaterial())

        val rook = GameState()
        assertTrue(rook.setFen("4k3/8/8/8/8/8/8/4KR2 w - - 0 1"))
        assertFalse(rook.insufficientMaterial())
    }

    @Test
    fun fenRoundTripKeepsThePosition() {
        val game = GameState()
        val fen = "r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 3 3"
        assertTrue(game.setFen(fen))
        assertEquals(fen, game.toFen())
    }

    @Test
    fun legalMovesSurviveMakeAndUnmake() {
        val game = GameState()
        val before = game.toFen()
        for (move in moves(game)) {
            game.makeMove(move)
            game.unmakeMove()
        }
        assertEquals(before, game.toFen())
    }

    @Test
    fun sanUsesDisambiguation() {
        val game = GameState()
        assertTrue(game.setFen("4k3/8/8/8/8/8/8/R3K2R w KQ - 0 1"))
        val notations = moves(game).map { san(game, it) }
        assertTrue(notations.contains("O-O"))
        assertTrue(notations.contains("O-O-O"))
        assertTrue(notations.contains("Ra8+"))
    }
}

class ChessEngineTest {

    @Test
    fun engineTakesTheFreeQueen() {
        val game = GameState()
        assertTrue(game.setFen("4k3/8/8/3q4/4P3/8/8/4K3 w - - 0 1"))
        val best = Engine(Difficulty.MEDIUM).findBestMove(game)
        assertEquals(28L, Mv.from(best).toLong())
        assertEquals(35L, Mv.to(best).toLong())
    }

    @Test
    fun engineFindsMateInOne() {
        val game = GameState()
        assertTrue(game.setFen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1"))
        val best = Engine(Difficulty.MEDIUM).findBestMove(game)
        game.makeMove(best)
        assertTrue(game.inCheck(BLACK))
        assertFalse(game.hasLegalMove())
    }

    @Test
    fun engineAlwaysReturnsALegalMove() {
        val game = GameState()
        val engine = Engine(Difficulty.EASY)
        var plies = 0
        while (plies < 16 && game.hasLegalMove()) {
            val before = game.legalMoves()
            val legal = (0 until before.size).map { before.moves[it] }
            val move = engine.findBestMove(game)
            assertTrue("engine returned an illegal move", legal.contains(move))
            game.makeMove(move)
            plies++
        }
        assertTrue(plies > 0)
    }
}

class ClockTest {

    @Test
    fun clockChargesOnlyTheSideToMove() {
        val c = GameClock(TimeControl.BLITZ, WHITE)
        assertEquals(180_000L, c.remaining(WHITE))
        assertEquals(180_000L, c.remaining(BLACK))
        c.start(0L)
        c.tick(5_000L)
        assertEquals(175_000L, c.remaining(WHITE))
        assertEquals(180_000L, c.remaining(BLACK))

        c.press(WHITE, BLACK, 5_000L)
        assertEquals(177_000L, c.remaining(WHITE)) // the 2 second increment
        c.tick(6_500L)
        assertEquals(178_500L, c.remaining(BLACK))
        assertEquals(BLACK, c.active)

        c.pause(6_500L)
        c.tick(100_000L)
        assertEquals(178_500L, c.remaining(BLACK))
        assertEquals(177_000L, c.remaining(WHITE))
    }

    @Test
    fun flaggingEndsTheGame() {
        val c = GameClock(TimeControl.BULLET, WHITE)
        c.start(0L)
        c.tick(30_000L)
        assertEquals(-1, c.flagged())
        c.tick(61_000L)
        assertEquals(WHITE, c.flagged())
    }

    @Test
    fun theIncrementArrivesWithTheMove() {
        val c = GameClock(TimeControl.BLITZ, WHITE)
        c.start(0L)
        c.tick(177_000L)
        assertEquals(-1, c.flagged())
        c.press(WHITE, BLACK, 177_000L)
        assertEquals(5_000L, c.remaining(WHITE))
        assertEquals(-1, c.flagged())
        assertEquals(BLACK, c.active)
    }

    @Test
    fun casualHasNoClock() {
        val c = GameClock(TimeControl.CASUAL, WHITE)
        c.start(0L)
        c.tick(1_000_000L)
        assertEquals(-1, c.flagged())
        c.press(WHITE, BLACK, 1_000_000L)
        assertEquals(BLACK, c.active)
    }

    @Test
    fun pauseAndResumeKeepTheSideAndTheIncrement() {
        val c = GameClock(TimeControl.BLITZ, WHITE)
        c.start(0L)
        c.tick(10_000L)
        c.pause(10_000L)

        c.tick(60_000L)
        assertEquals(170_000L, c.remaining(WHITE))
        assertEquals(180_000L, c.remaining(BLACK))
        assertEquals(WHITE, c.active)

        c.resume(100_000L)
        c.tick(105_000L)
        assertEquals(165_000L, c.remaining(WHITE))
        c.press(WHITE, BLACK, 105_000L)
        assertEquals(167_000L, c.remaining(WHITE))
        assertEquals(BLACK, c.active)
    }

    @Test
    fun timeControlsHaveDistinctKeys() {
        val keys = TimeControl.ALL.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertEquals("blitz", TimeControl.byKey("blitz").key)
        assertEquals("casual", TimeControl.byKey("nonsense").key)
    }
}

class AnalysisTest {

    private fun play(state: GameState, vararg moves: String): List<Int> {
        val out = ArrayList<Int>()
        for (s in moves) {
            val m = Openings.findMove(state, s)
            assertNotNull("illegal move $s", m)
            state.makeMove(m!!)
            out.add(m)
        }
        return out
    }

    @Test
    fun reviewMarksTheBlunderThatAllowsMate() {
        val state = GameState()
        val moves = play(state, "e4", "e5", "Qh5", "Nc6", "Bc4", "Nf6", "Qxf7#")
        val review = Analysis.review(moves)
        assertNotNull(review)
        assertEquals(moves.size, review!!.moves.size)

        val blunder = review.moves[5]
        assertEquals("Nf6", blunder.san)
        assertTrue(
            "3...Nf6 walks into mate in one, it must not be called good",
            blunder.verdict == Verdict.MISTAKE || blunder.verdict == Verdict.BLUNDER
        )
        assertTrue(blunder.bestSan != "Nf6")

        assertEquals(Verdict.BEST, review.moves[6].verdict)
        assertEquals("Qxf7#", review.moves[6].san)
    }

    @Test
    fun reviewOfAnOrdinaryGameHasNoBlunders() {
        val state = GameState()
        val moves = play(state, "e4", "e5", "Nf3", "Nc6")
        val review = Analysis.review(moves)
        assertNotNull(review)
        assertEquals(0, review!!.count(Verdict.BLUNDER))
        for (m in review.moves) {
            assertTrue("a quiet opening move cannot be a blunder: ${m.san}", m.verdict != Verdict.BLUNDER)
        }
    }

    @Test
    fun accuracyStaysWithinBounds() {
        val state = GameState()
        val moves = play(state, "e4", "e5", "Qh5", "Nc6", "Bc4", "Nf6", "Qxf7#")
        val review = Analysis.review(moves)!!
        assertTrue(review.accuracy(true) in 0..100)
        assertTrue(review.accuracy(false) in 0..100)
        assertEquals(0, Analysis.review(emptyList())!!.accuracy(true))
    }

    @Test
    fun winPercentIsAClampedCurve() {
        assertEquals(50, Analysis.winPercent(0))
        assertTrue(Analysis.winPercent(300) > 60)
        assertTrue(Analysis.winPercent(-300) < 40)
        assertEquals(100, Analysis.winPercent(100_000))
        assertEquals(0, Analysis.winPercent(-100_000))
        assertTrue(Analysis.winPercent(100) > Analysis.winPercent(-100))
    }

    @Test
    fun replayRebuildsThePosition() {
        val state = GameState()
        val moves = play(state, "e4", "e5", "Nf3", "Nc6")
        assertEquals(state.toFen(), Analysis.replay(moves).toFen())
    }

    @Test
    fun analyzingASavedGameStepsBackToTheStart() {
        val played = GameState()
        val moves = play(played, "e4", "e5", "Nf3", "Nc6", "Bc4")
        val endFen = played.toFen()

        val analysis = GameState()
        for (m in moves) {
            assertTrue("the saved move must be legal on the analysis board", analysis.isLegal(m))
            analysis.makeMove(m)
        }
        assertEquals("the analysis opens on the game's final position", endFen, analysis.toFen())
        assertTrue("the player can go on from there", analysis.hasLegalMove())

        for (i in moves.indices.reversed()) analysis.unmakeMove()
        assertEquals("undo walks back to the start", GameState().toFen(), analysis.toFen())
    }
}

class ArchiveCodecTest {

    @Test
    fun archiveSurvivesARoundTrip() {
        val games = listOf(
            ArchivedGame(
                id = 1L,
                moves = intArrayOf(1, 2, 3),
                pgn = "[Event \"Casual game\"]\n[White \"Player\"]\n\n1. e4 e5 1-0",
                result = "1-0",
                title = "Checkmate",
                detail = "White wins",
                mode = "ai",
                difficulty = "Medium",
                humanColor = 0,
                savedAt = 1_700_000_000_000L,
                finished = true,
                timeControl = "blitz"
            ),
            ArchivedGame(
                id = 2L,
                moves = intArrayOf(),
                pgn = "",
                result = "*",
                title = "In progress",
                detail = "White to move",
                mode = "local",
                difficulty = "Easy",
                humanColor = 8,
                savedAt = 2L,
                finished = false,
                timeControl = "casual"
            )
        )

        val decoded = ArchiveCodec.decode(ArchiveCodec.encode(games))
        assertEquals(2, decoded.size)

        val first = decoded[0]
        assertEquals(1L, first.id)
        assertTrue(first.moves.contentEquals(intArrayOf(1, 2, 3)))
        assertTrue(first.pgn.contains("\n"))
        assertTrue(first.pgn.contains("1. e4 e5"))
        assertEquals("1-0", first.result)
        assertEquals("Checkmate", first.title)
        assertEquals("White wins", first.detail)
        assertEquals("ai", first.mode)
        assertEquals("Medium", first.difficulty)
        assertEquals(0, first.humanColor)
        assertEquals(1_700_000_000_000L, first.savedAt)
        assertTrue(first.finished)
        assertEquals("blitz", first.timeControl)

        val second = decoded[1]
        assertTrue(second.moves.isEmpty())
        assertFalse(second.finished)
        assertFalse(second.resumable)
        assertEquals("White to move", second.detail)
        assertEquals("casual", second.timeControl)
    }

    @Test
    fun emptyArchiveDecodesToNothing() {
        assertTrue(ArchiveCodec.decode("").isEmpty())
        assertTrue(ArchiveCodec.decode(ArchiveCodec.encode(emptyList())).isEmpty())
    }

    @Test
    fun unfinishedGameWithMovesIsResumable() {
        val game = ArchivedGame(
            id = 3L,
            moves = intArrayOf(1),
            pgn = "",
            result = "*",
            title = "In progress",
            detail = "Black to move",
            mode = "ai",
            difficulty = "Hard",
            humanColor = 0,
            savedAt = 5L,
            finished = false
        )
        assertTrue(game.resumable)
    }
}

class PuzzleTest {

    private fun replay(state: GameState, line: String): Boolean {
        val tokens = line.split(" ").filter { it.isNotEmpty() && !it.endsWith(".") }
        for (token in tokens) {
            val m = Openings.findMove(state, token) ?: return false
            state.makeMove(m)
        }
        return true
    }

    @Test
    fun everyFenIsAValidPosition() {
        for (p in Puzzles.ALL) {
            val state = GameState()
            assertTrue(p.id, state.setFen(p.fen))
            assertTrue(p.id + " must have legal moves", state.hasLegalMove())
            assertFalse(p.id + " must not already be checkmate", PuzzleRules.isMate(state))
        }
    }

    @Test
    fun everyMatePuzzleHasAMateInOne() {
        for (p in Puzzles.ALL) {
            if (p.goal != PuzzleGoal.MATE) continue
            val state = GameState()
            state.setFen(p.fen)
            assertTrue(p.id, PuzzleRules.hasMateInOne(state))
        }
    }

    @Test
    fun mateInTwoPuzzlesAreNotMateInOneAndForceMate() {
        for (p in Puzzles.ALL) {
            if (p.goal != PuzzleGoal.MATE_IN_2) continue
            val state = GameState()
            state.setFen(p.fen)
            assertFalse(p.id + " is already mate in one", PuzzleRules.hasMateInOne(state))

            val moves = state.legalMoves()
            var found = false
            for (i in 0 until moves.size) {
                val m = moves.moves[i]
                state.makeMove(m)
                val forces = PuzzleRules.forcesMateInOne(state)
                state.unmakeMove()
                if (forces) {
                    found = true
                    break
                }
            }
            assertTrue(p.id + " has no forced mate in two", found)
        }
    }

    @Test
    fun everyWinPuzzleHasAWinningMove() {
        for (p in Puzzles.ALL) {
            if (p.goal != PuzzleGoal.WIN) continue
            val state = GameState()
            state.setFen(p.fen)
            val moves = state.legalMoves()
            var found = false
            for (i in 0 until moves.size) {
                if (PuzzleRules.solved(p.fen, moves.moves[i], p.goal)) {
                    found = true
                    break
                }
            }
            assertTrue(p.id + " has no move that wins material", found)
        }
    }

    @Test
    fun solutionLinesAreLegalAndEndInMate() {
        for (p in Puzzles.ALL) {
            val state = GameState()
            assertTrue(p.id, state.setFen(p.fen))
            assertTrue(p.id + ": the stated line must be legal", replay(state, p.solution))
            if (p.goal == PuzzleGoal.MATE || p.goal == PuzzleGoal.MATE_IN_2) {
                assertTrue(p.id + ": the stated line must end in mate", PuzzleRules.isMate(state))
            }
            assertTrue(p.id + ": the move list and the notes must line up", p.solution.isNotEmpty())
        }
    }

    @Test
    fun aWrongMoveDoesNotSolveThePuzzle() {
        val p = Puzzles.byId("win-the-queen")!!
        val state = GameState()
        state.setFen(p.fen)
        val moves = state.legalMoves()
        var wrong = 0
        for (i in 0 until moves.size) {
            val m = moves.moves[i]
            if (!PuzzleRules.solved(p.fen, m, p.goal)) {
                wrong = m
                break
            }
        }
        assertTrue("there must be a move that is not the answer", wrong != 0)
        assertFalse(PuzzleRules.solved(p.fen, wrong, p.goal))
    }

    @Test
    fun dailyPuzzleIsStableThroughTheDay() {
        assertEquals(Puzzles.dailyIndex(20_000), Puzzles.dailyIndex(20_000))
        val a = Puzzles.daily(20_000)
        val b = Puzzles.daily(20_001)
        assertNotNull(a)
        assertNotNull(b)
        assertTrue(Puzzles.dailyIndex(-5) in Puzzles.ALL.indices)
    }
}

class PuzzleProgressTest {

    @Test
    fun streakCountsConsecutiveDaysOnly() {
        val day = 1_000L
        var state = PuzzleState()

        state = PuzzleProgress.afterSolve(state, day)
        assertEquals(1, state.streak)
        assertEquals(1, state.best)
        assertTrue(state.solvedToday(day))

        state = PuzzleProgress.afterSolve(state, day)
        assertEquals("solving twice on one day counts once", 1, state.streak)

        state = PuzzleProgress.afterSolve(state, day + 1)
        assertEquals(2, state.streak)
        assertEquals(2, state.best)

        val afterGap = PuzzleProgress.afterSolve(state, day + 3)
        assertEquals(1, afterGap.streak)
        assertEquals(2, afterGap.best)
        assertEquals(3, afterGap.solved)
    }

    @Test
    fun theActiveStreakIsZeroAfterAMissedDay() {
        val day = 1_000L
        var state = PuzzleProgress.afterSolve(PuzzleState(), day)
        state = PuzzleProgress.afterSolve(state, day + 1)
        assertEquals(2, state.activeStreak(day + 1))
        assertEquals(2, state.activeStreak(day + 2))
        assertEquals(0, state.activeStreak(day + 3))
    }
}

class PuzzleArchiveTest {

    @Test
    fun theArchiveIsThirtyDaysNewestFirst() {
        val today = 20_000L
        val days = PuzzleArchive.recent(today, emptySet())
        assertEquals(30, PuzzleLog.DAYS)
        assertEquals(30, days.size)
        assertEquals(today, days.first().day)
        assertEquals(today - 29, days.last().day)
        for (i in days.indices) {
            if (i > 0) assertEquals(days[i - 1].day - 1, days[i].day)
            assertEquals(Puzzles.daily(days[i].day), days[i].puzzle)
            assertFalse(days[i].solved)
        }
    }

    @Test
    fun onlyTheLoggedDaysCarryATick() {
        val today = 20_000L
        val solved = setOf(today, today - 5, today - 29, today - 30)
        val days = PuzzleArchive.recent(today, solved)
        assertEquals(30, days.size)
        for (d in days) {
            val tick = d.day == today || d.day == today - 5 || d.day == today - 29
            assertEquals("day ${d.day}", tick, d.solved)
        }
    }

    @Test
    fun theLogRoundTripsAsPlainText() {
        val days = setOf(19_999L, 20_000L, 12L)
        assertEquals(days, PuzzleLog.decode(PuzzleLog.encode(days)))
        assertTrue(PuzzleLog.decode("").isEmpty())
        assertTrue(PuzzleLog.decode("junk,,x").isEmpty())
    }

    @Test
    fun solvingADayAddsItToTheLog() {
        val today = 20_000L
        val log = PuzzleLog.afterSolve(setOf(today - 1), today, today)
        assertTrue(log.contains(today))
        assertTrue(log.contains(today - 1))
        assertEquals(log, PuzzleLog.afterSolve(log, today, today))
    }

    @Test
    fun daysPastTheWindowDropOutOfTheLog() {
        val today = 20_000L
        val first = today - PuzzleLog.DAYS + 1
        val log = PuzzleLog.afterSolve(setOf(first - 1, first, today), today, today)
        assertFalse(log.contains(first - 1))
        assertTrue(log.contains(first))
        assertTrue(log.contains(today))
    }

    @Test
    fun aSolvedDayTicksItsCard() {
        val today = 20_000L
        val log = PuzzleLog.afterSolve(emptySet(), today - 3, today)
        val days = PuzzleArchive.recent(today, log)
        assertTrue(days.first { it.day == today - 3 }.solved)
        assertFalse(days.first { it.day == today - 2 }.solved)
    }
}

class OpeningTest {

    @Test
    fun everyLineIsLegal() {
        for (opening in Openings.ALL) {
            assertEquals(opening.id, opening.moves.size, opening.notes.size)
            val state = GameState()
            for (i in opening.moves.indices) {
                val m = Openings.findMove(state, opening.moves[i])
                assertNotNull("${opening.id}: move ${i + 1} (${opening.moves[i]}) is illegal", m)
                state.makeMove(m!!)
            }
            assertTrue(opening.idea.isNotEmpty())
        }
    }

    @Test
    fun theTrainerPlaysTheOpponentSide() {
        val italian = Openings.byId("italian")!!
        val trainer = OpeningTrainer(italian)
        assertTrue(trainer.playerTurn)
        assertNullMove(trainer.opponentMove())

        val e4 = Openings.findMove(trainer.state, "e4")!!
        assertTrue(trainer.playerMove(e4))
        assertEquals(1, trainer.correct)
        assertFalse(trainer.playerTurn)

        val reply = trainer.opponentMove()
        assertTrue(reply != 0)
        assertTrue(trainer.playerTurn)
        assertEquals("Nf3", trainer.expectedSan())
    }

    @Test
    fun leavingTheBookIsReportedWithTheExpectedMove() {
        val italian = Openings.byId("italian")!!
        val trainer = OpeningTrainer(italian)
        trainer.playerMove(Openings.findMove(trainer.state, "e4")!!)
        trainer.opponentMove()

        val book = trainer.expectedMove()!!
        val all = trainer.state.legalMoves()
        var offBook = 0
        for (i in 0 until all.size) {
            if (all.moves[i] != book) {
                offBook = all.moves[i]
                break
            }
        }
        assertTrue(offBook != 0)
        assertFalse(trainer.playerMove(offBook))
        assertTrue(trainer.outOfTheory)
        assertEquals("Nf3", trainer.missed)
        assertEquals(1, trainer.correct)
    }

    @Test
    fun theTrainerPlaysBlackWhenTheLineIsABlackDefence() {
        val najdorf = Openings.byId("najdorf")!!
        assertFalse(najdorf.trainWhite)
        val trainer = OpeningTrainer(najdorf)
        assertFalse(trainer.playerTurn)

        // the opponent (White) starts from the book
        assertEquals("e4", trainer.expectedSan())
        assertTrue(trainer.opponentMove() != 0)
        assertTrue(trainer.playerTurn)
        assertEquals("c5", trainer.expectedSan())
    }

    @Test
    fun progressIsRecordedPerLine() {
        var progress = emptyMap<String, Int>()
        progress = OpeningProgress.record(progress, "italian", 2)
        progress = OpeningProgress.record(progress, "italian", 1)
        assertEquals(2, progress["italian"])

        val decoded = OpeningProgress.decode(OpeningProgress.encode(progress))
        assertEquals(2, decoded["italian"])

        val italian = Openings.byId("italian")!!
        assertFalse(OpeningProgress.learned(decoded, italian))
        val complete = OpeningProgress.record(progress, "italian", 6)
        assertTrue(OpeningProgress.learned(complete, italian))
    }

    private fun assertNullMove(move: Int) {
        assertEquals(0, move)
    }
}

class GeometryTest {

    private fun heightOf(mesh: MeshData): Float {
        var top = -Float.MAX_VALUE
        for (v in 0 until mesh.vertexCount) {
            val y = mesh.vertices[v * MeshData.FLOATS + 1]
            if (y > top) top = y
        }
        return top
    }

    private fun check(mesh: MeshData, maxRadius: Float) {
        assertTrue("a mesh needs geometry", mesh.vertexCount > 0)
        assertTrue("a mesh needs faces", mesh.indices.isNotEmpty())
        assertEquals("whole triangles only", 0, mesh.indices.size % 3)

        for (i in mesh.indices) {
            val index = i.toInt()
            assertTrue("index $index inside the vertex buffer", index >= 0 && index < mesh.vertexCount)
        }

        for (v in 0 until mesh.vertexCount) {
            val base = v * MeshData.FLOATS
            val x = mesh.vertices[base]
            val y = mesh.vertices[base + 1]
            val z = mesh.vertices[base + 2]
            val nx = mesh.vertices[base + 3]
            val ny = mesh.vertices[base + 4]
            val nz = mesh.vertices[base + 5]
            assertTrue("finite vertex", x.isFinite() && y.isFinite() && z.isFinite())
            assertTrue("finite normal", nx.isFinite() && ny.isFinite() && nz.isFinite())
            val length = sqrt(nx * nx + ny * ny + nz * nz)
            assertTrue("unit normal, got $length", length > 0.9f && length < 1.1f)
            assertTrue("radius $x,$z", abs(x) <= maxRadius && abs(z) <= maxRadius)
        }
    }

    @Test
    fun everyPieceIsAVolumeThatFitsItsSquare() {
        for (type in 1..6) {
            val mesh = Pieces.build(type)
            check(mesh, 0.5f)
            assertTrue("piece $type is a real volume", mesh.vertexCount > 200)

            var bottom = Float.MAX_VALUE
            var top = -Float.MAX_VALUE
            for (v in 0 until mesh.vertexCount) {
                val base = v * MeshData.FLOATS
                val x = mesh.vertices[base]
                val z = mesh.vertices[base + 2]
                val y = mesh.vertices[base + 1]
                assertTrue("piece $type stays inside its square", abs(x) <= 0.5f && abs(z) <= 0.5f)
                assertTrue("piece $type stands on the board", y >= -0.001f)
                if (y < bottom) bottom = y
                if (y > top) top = y
            }
            assertEquals("piece $type starts on the board", 0f, bottom, 0.01f)
            assertTrue("piece $type has a real height", top > 0.5f)
            assertEquals("piece $type matches its stated height", Pieces.height(type), top, 0.09f)
        }
    }

    @Test
    fun piecesKeepTheirProportions() {
        val pawn = heightOf(Pieces.build(PAWN))
        val bishop = heightOf(Pieces.build(BISHOP))
        val queen = heightOf(Pieces.build(QUEEN))
        val king = heightOf(Pieces.build(KING))
        val knight = heightOf(Pieces.build(KNIGHT))
        val rook = heightOf(Pieces.build(ROOK))

        assertTrue("king taller than queen", king > queen)
        assertTrue("queen taller than bishop", queen > bishop)
        assertTrue("bishop taller than pawn", bishop > pawn)
        assertTrue("knight taller than pawn", knight > pawn)
        assertTrue("rook taller than pawn", rook > pawn)
        assertTrue("nothing towers over the board", king <= 1.15f)
    }

    @Test
    fun theBoardIsSixtyFourUpwardFaces() {
        val colors = IntArray(64) { if (it % 2 == 0) 0xFFEEDDCC.toInt() else 0xFF223344.toInt() }
        val mesh = BoardGeometry.board(colors)
        assertEquals(64 * 4, mesh.vertexCount)
        assertEquals(64 * 6, mesh.indices.size)

        for (v in 0 until mesh.vertexCount) {
            val base = v * MeshData.FLOATS
            assertEquals("the board lies flat", 0f, mesh.vertices[base + 1], 0f)
            assertEquals("the board faces up", 1f, mesh.vertices[base + 4], 0.001f)
            assertTrue(abs(mesh.vertices[base]) <= BoardGeometry.HALF)
            assertTrue(abs(mesh.vertices[base + 2]) <= BoardGeometry.HALF)
        }
    }

    @Test
    fun theFrameSurroundsTheBoard() {
        val mesh = BoardGeometry.frame(0xFF2A2630.toInt())
        check(mesh, BoardGeometry.FRAME + 0.01f)
        for (v in 0 until mesh.vertexCount) {
            val base = v * MeshData.FLOATS
            val x = abs(mesh.vertices[base])
            val z = abs(mesh.vertices[base + 2])
            assertTrue("the frame never covers the squares", x >= BoardGeometry.HALF - 0.001f)
            assertTrue("the frame never covers the squares", z >= BoardGeometry.HALF - 0.001f)
        }
    }

    @Test
    fun markersLieFlatOnTheBoard() {
        check(BoardGeometry.disc(0.145f, 0xB8F2B24A.toInt()), 0.2f)
        check(BoardGeometry.ring(0.335f, 0.405f, 0xA0EE6B4D.toInt()), 0.45f)
    }

    @Test
    fun markShapesLieFlatFacingUp() {
        val square = BoardGeometry.square(0xFFFFFFFF.toInt())
        check(square, 0.51f)
        assertEquals(4, square.vertexCount)
        assertEquals(6, square.indices.size)

        val shaft = BoardGeometry.shaft(0xFFFFFFFF.toInt())
        check(shaft, 1.01f)
        assertEquals(4, shaft.vertexCount)
        assertEquals(6, shaft.indices.size)

        val head = BoardGeometry.arrowHead(0xFFFFFFFF.toInt())
        check(head, 0.51f)
        assertEquals(3, head.vertexCount)
        assertEquals(3, head.indices.size)

        for (mesh in listOf(square, shaft, head)) {
            for (v in 0 until mesh.vertexCount) {
                val base = v * MeshData.FLOATS
                assertEquals("the mark lies flat", 0f, mesh.vertices[base + 1], 0.0001f)
                assertEquals("the mark faces up", 1f, mesh.vertices[base + 4], 0.001f)
            }
        }
    }

    @Test
    fun squaresMapToTheBoardPlane() {
        assertEquals(-3.5f, BoardGeometry.squareX(0), 0.0001f)
        assertEquals(3.5f, BoardGeometry.squareX(7), 0.0001f)
        assertEquals(3.5f, BoardGeometry.squareZ(0), 0.0001f)
        assertEquals(-3.5f, BoardGeometry.squareZ(56), 0.0001f)
        assertEquals(-3.5f, BoardGeometry.squareX(56), 0.0001f)
    }

    @Test
    fun blendingStaysInsideTheColourSpace() {
        assertEquals(0xFF000000.toInt(), BoardGeometry.blend(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0f))
        assertEquals(0xFFFFFFFF.toInt(), BoardGeometry.blend(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 1f))
        assertEquals(0x7F7F7F, BoardGeometry.blend(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0.5f) and 0xFFFFFF)
        val lifted = BoardGeometry.blend(0xFFEFE3CB.toInt(), 0xFFF2B24A.toInt(), 0.55f)
        assertEquals(0xFF, (lifted ushr 24) and 0xFF)
    }
}

class MaterialTest {

    private fun luminance(color: Int): Float {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        return 0.299f * r + 0.587f * g + 0.114f * b
    }

    @Test
    fun theFiveFinishesAreAvailable() {
        assertEquals(5, Material.ALL.size)
        assertEquals(
            listOf("wood", "marble", "ceramic", "obsidian", "ivory"),
            Material.ALL.map { it.key }
        )
        assertEquals(5, Material.ALL.map { it.pattern }.toSet().size)
        for (m in Material.ALL) {
            assertTrue(m.title.isNotEmpty())
            assertTrue(m.note.isNotEmpty())
        }
    }

    @Test
    fun everyFinishKeepsALightSideAndADarkSide() {
        for (m in Material.ALL) {
            assertTrue("${m.key}: the light side must be light", luminance(m.light) > 0.55f)
            assertTrue("${m.key}: the dark side must be dark", luminance(m.dark) < 0.45f)
            assertTrue("${m.key}: grain in range", m.grain > 0f && m.grain <= 1f)
            assertTrue("${m.key}: specular in range", m.specular >= 0f && m.specular < 1f)
            assertTrue("${m.key}: shininess is positive", m.shininess > 0f)
        }
    }

    @Test
    fun theLookupFallsBackToAFinishThatExists() {
        for (i in Material.ALL.indices) {
            assertEquals(Material.ALL[i], Material.byIndex(i))
            assertEquals(Material.ALL[i], Material.byKey(Material.ALL[i].key))
        }
        assertEquals(Material.WOOD, Material.byIndex(-1))
        assertEquals(Material.WOOD, Material.byIndex(99))
        assertEquals(Material.WOOD, Material.byKey("nope"))
        assertEquals(Material.WOOD, Material.byKey(null))
    }

    @Test
    fun theChannelsStayInRange() {
        for (m in Material.ALL) {
            for (c in m.lightChannels()) assertTrue(c >= 0f && c <= 1f)
            for (c in m.darkChannels()) assertTrue(c >= 0f && c <= 1f)
        }
        val marble = Material.MARBLE.lightChannels()
        assertEquals(239 / 255f, marble[0], 0.001f)
        assertEquals(232 / 255f, marble[2], 0.001f)
    }
}

class MotionTest {

    @Test
    fun theArcStartsAndEndsOnTheBoard() {
        val start = Motion.position(1f, 2f, -3f, -4f, 0f)
        assertEquals(1f, start[0], 0.0001f)
        assertEquals(0f, start[1], 0.0001f)
        assertEquals(2f, start[2], 0.0001f)

        val end = Motion.position(1f, 2f, -3f, -4f, 1f)
        assertEquals(-3f, end[0], 0.0001f)
        assertEquals(0f, end[1], 0.0001f)
        assertEquals(-4f, end[2], 0.0001f)
    }

    @Test
    fun theArcLiftsThePieceOverTheBoard() {
        val mid = Motion.position(0f, 0f, 4f, 0f, 0.5f)
        assertEquals(2f, mid[0], 0.0001f)
        assertEquals(Motion.LIFT, mid[1], 0.001f)

        for (step in 0..20) {
            val point = Motion.position(0f, 0f, 4f, 0f, step / 20f)
            assertTrue("never below the board", point[1] >= -0.0001f)
            assertTrue("never past the target", point[0] >= -0.0001f && point[0] <= 4.0001f)
        }
    }

    @Test
    fun theEaseIsSmoothAndMonotonic() {
        assertEquals(0f, Motion.ease(0f), 0.0001f)
        assertEquals(1f, Motion.ease(1f), 0.0001f)
        assertEquals(0.5f, Motion.ease(0.5f), 0.0001f)
        assertEquals(0f, Motion.ease(-1f), 0.0001f)
        assertEquals(1f, Motion.ease(2f), 0.0001f)

        var previous = -1f
        for (step in 0..40) {
            val e = Motion.ease(step / 40f)
            assertTrue(e >= previous)
            assertTrue(e >= 0f && e <= 1f)
            previous = e
        }
    }

    @Test
    fun aCapturedPieceShrinksAwayAndTheDragLifts() {
        assertEquals(1f, Motion.captureScale(0f), 0.0001f)
        assertEquals(1f - Motion.CAPTURE_DROP, Motion.captureScale(1f), 0.0001f)
        assertTrue(Motion.captureScale(0.5f) < 1f)
        assertTrue(Motion.DRAG_LIFT > 0f && Motion.DRAG_LIFT < Motion.LIFT)
    }
}

class QualityTest {

    @Test
    fun theThreeProfilesLowerEveryCost() {
        assertEquals(3, Quality.ALL.size)
        val high = Quality.HIGH
        val balanced = Quality.BALANCED
        val performance = Quality.PERFORMANCE

        assertTrue("high renders the most pixels", high.renderScale > balanced.renderScale)
        assertTrue("performance renders the fewest pixels", balanced.renderScale > performance.renderScale)
        assertTrue("only high keeps anti-aliasing", high.antialias && !balanced.antialias && !performance.antialias)
        assertTrue("shadows go away at the bottom", high.shadows > balanced.shadows && balanced.shadows > performance.shadows)
        assertEquals(0, performance.shadows)
        assertEquals(setOf("high", "balanced", "performance"), Quality.ALL.map { it.key }.toSet())

        for (q in Quality.ALL) {
            assertTrue(q.title.isNotEmpty())
            assertTrue(q.note.isNotEmpty())
            assertTrue(q.resolutionScale > 0f && q.resolutionScale <= 1f)
            assertTrue(q.renderScale > 0f)
        }
    }

    @Test
    fun theDeviceDecidesWhenTheSettingSaysAuto() {
        // An old GPU: only OpenGL ES 2.0.
        assertEquals(Quality.PERFORMANCE, QualityRules.pick(2.0f, 8, 2_000_000))
        // Few cores: even with a new GPU there is not enough CPU for the top profile.
        assertEquals(Quality.PERFORMANCE, QualityRules.pick(3.2f, 4, 2_000_000))
        // A modern phone: ES 3.2, eight cores, a 1080p screen.
        assertEquals(Quality.HIGH, QualityRules.pick(3.2f, 8, 2_500_000))
        // A very large screen pulls the same phone back one notch.
        assertEquals(Quality.BALANCED, QualityRules.pick(3.2f, 8, 9_000_000))
        // ES 3.0 sits in the middle.
        assertEquals(Quality.BALANCED, QualityRules.pick(3.0f, 8, 2_500_000))
    }

    @Test
    fun theSettingWinsOverTheDevice() {
        assertEquals(Quality.HIGH, QualityRules.resolve("high", 2.0f, 2, 9_000_000))
        assertEquals(Quality.PERFORMANCE, QualityRules.resolve("performance", 3.2f, 8, 2_500_000))
        assertEquals(
            QualityRules.pick(3.2f, 8, 2_500_000),
            QualityRules.resolve(QualityRules.AUTO, 3.2f, 8, 2_500_000)
        )
        assertEquals(
            QualityRules.pick(3.2f, 8, 2_500_000),
            QualityRules.resolve(null, 3.2f, 8, 2_500_000)
        )
        assertEquals(
            QualityRules.pick(3.2f, 8, 2_500_000),
            QualityRules.resolve("nonsense", 3.2f, 8, 2_500_000)
        )
    }

    @Test
    fun aProfileNeverStepsDownPastPerformance() {
        assertEquals(Quality.BALANCED, QualityRules.stepDown(Quality.HIGH))
        assertEquals(Quality.PERFORMANCE, QualityRules.stepDown(Quality.BALANCED))
        assertTrue(QualityRules.stepDown(Quality.PERFORMANCE) == null)
    }

    @Test
    fun slowGpusAreRecognisedByName() {
        assertTrue(QualityRules.gpuIsSlow("Adreno (TM) 308"))
        assertTrue(QualityRules.gpuIsSlow("Mali-400 MP"))
        assertTrue(QualityRules.gpuIsSlow("PowerVR SGX 544MP"))
        assertFalse(QualityRules.gpuIsSlow("Adreno (TM) 640"))
        assertFalse(QualityRules.gpuIsSlow("Mali-G78 MP14"))
        assertFalse(QualityRules.gpuIsSlow(null))
    }

    @Test
    fun theVersionStringIsReadSafely() {
        assertEquals(3.2f, QualityRules.parseVersion("3.2"), 0.0001f)
        assertEquals(2.0f, QualityRules.parseVersion("2.0"), 0.0001f)
        assertEquals(3.0f, QualityRules.parseVersion("3"), 0.0001f)
        assertEquals(2.0f, QualityRules.parseVersion(null), 0.0001f)
        assertEquals(2.0f, QualityRules.parseVersion(""), 0.0001f)
        assertEquals(2.0f, QualityRules.parseVersion("junk"), 0.0001f)
    }

    @Test
    fun theBudgetOnlyReportsAfterAWholeWindow() {
        val budget = FrameBudget(20f, window = 4)
        assertFalse(budget.add(30f))
        assertFalse(budget.add(30f))
        assertFalse(budget.add(30f))
        assertTrue("four slow frames in a row are a slow profile", budget.add(30f))
        assertFalse("the window starts again after a report", budget.add(30f))

        val fast = FrameBudget(20f, window = 4)
        repeat(16) { assertFalse(fast.add(8f)) }

        val mixed = FrameBudget(20f, window = 4)
        mixed.add(10f)
        mixed.add(50f)
        mixed.add(10f)
        assertFalse("the average of the window decides, not one slow frame", mixed.add(10f))
        mixed.reset()
        assertFalse(mixed.add(50f))
    }
}

class PgnTest {

    private val sample = """
        [Event "Casual game"]
        [Site "Gambit"]
        [White "Player"]
        [Black "Vera"]
        [Result "1-0"]

        1. e4 e5 2. Qh5 Nc6 3. Bc4 Nf6 4. Qxf7# 1-0
    """.trimIndent()

    private fun game(text: String): com.gambit.chess.data.PgnGame {
        val read = Pgn.read(text)
        assertTrue("expected a game, got $read", read is PgnRead.Ok)
        return (read as PgnRead.Ok).game
    }

    @Test
    fun tagsAndMovesAreRead() {
        val g = game(sample)
        assertEquals("Player", g.white)
        assertEquals("Vera", g.black)
        assertEquals("1-0", g.result)
        assertEquals(listOf("e4", "e5", "Qh5", "Nc6", "Bc4", "Nf6", "Qxf7#"), g.moves)
    }

    @Test
    fun commentsVariationsAndNagsAreSkipped() {
        val g = game("1. e4 {King's pawn} e5 (1... c5 2. Nf3 \$1 d6) 2. Nf3 \$1 Nc6 *")
        assertEquals(listOf("e4", "e5", "Nf3", "Nc6"), g.moves)
        assertEquals("*", g.result)
    }

    @Test
    fun numbersGluedToMovesAreRemoved() {
        val g = game("1.e4 e5 2.Nf3 Nc6 3...Bb5 a6")
        assertEquals(listOf("e4", "e5", "Nf3", "Nc6", "Bb5", "a6"), g.moves)
    }

    @Test
    fun theMovesReplayFromTheStartPosition() {
        val g = game(sample)
        val replay = Pgn.replay(g.moves)
        assertTrue("nothing should fail", replay.failed == null)
        assertEquals(7, replay.moves.size)
        val state = Analysis.replay(replay.moves)
        assertTrue(state.inCheck(state.side))
        assertFalse(state.hasLegalMove())
    }

    @Test
    fun anIllegalMoveStopsTheImportAndIsNamed() {
        val g = game("1. e4 e5 2. Ke7 Nf6")
        val replay = Pgn.replay(g.moves)
        assertEquals("Ke7", replay.failed)
        assertEquals(2, replay.moves.size)

        val mate = game("1. e4 e5 2. Qh5 Nc6 3. Bc4 Nf6 4. Qxf7# 5. e5")
        val afterMate = Pgn.replay(mate.moves)
        assertEquals("e5", afterMate.failed)
        assertEquals(7, afterMate.moves.size)
    }

    @Test
    fun castlingWithZerosIsAccepted() {
        val replay = Pgn.replay(listOf("e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5", "d3", "d6", "0-0"))
        assertTrue(replay.failed == null)
        assertEquals(9, replay.moves.size)
    }

    @Test
    fun emptyOrMoveLessTextIsRefused() {
        assertTrue(Pgn.read("") is PgnRead.Failed)
        assertTrue(Pgn.read("   \n  ") is PgnRead.Failed)
        assertTrue(Pgn.read("1-0") is PgnRead.Failed)
    }
}

class PgnShareTest {

    private fun movesOf(vararg san: String): IntArray =
        Pgn.replay(san.toList()).moves.toIntArray()

    private fun saved(
        id: Long,
        moves: IntArray,
        pgn: String,
        result: String
    ): ArchivedGame = ArchivedGame(
        id = id,
        moves = moves,
        pgn = pgn,
        result = result,
        title = if (result == "*") "In progress" else "Checkmate",
        detail = if (result == "*") "White to move" else "White wins",
        mode = "ai",
        difficulty = "Hard",
        humanColor = 0,
        savedAt = 10L,
        finished = result != "*"
    )

    @Test
    fun aStoredPgnGoesOutAsItIs() {
        val stored = "[Event \"Casual game\"]\n[Site \"Gambit\"]\n[Date \"2026.03.05\"]\n" +
            "[White \"Player\"]\n[Black \"Hard engine\"]\n[Result \"1-0\"]\n\n" +
            "1. e4 e5 2. Nf3 Nc6 1-0"
        val game = saved(1L, movesOf("e4", "e5", "Nf3", "Nc6"), stored, "1-0")
        val text = PgnShare.text(game)
        assertEquals(stored, text)
        assertTrue(text!!.contains("[White \"Player\"]"))
        assertTrue(text.contains("[Black \"Hard engine\"]"))
        assertTrue(text.contains("[Result \"1-0\"]"))
    }

    @Test
    fun aGameWithNoMovesHasNothingToShare() {
        assertTrue(PgnShare.text(saved(2L, intArrayOf(), "", "*")) == null)
        val tagged = "[White \"Player\"]\n[Black \"Vera\"]\n[Result \"*\"]\n\n*"
        assertTrue(PgnShare.text(saved(3L, intArrayOf(), tagged, "*")) == null)
    }

    @Test
    fun aGameWithoutAStoredPgnIsWrittenFromItsMoves() {
        val game = saved(
            4L,
            movesOf("e4", "e5", "Qh5", "Nc6", "Bc4", "Nf6", "Qxf7#"),
            "",
            "1-0"
        )
        val text = PgnShare.text(game)
        assertNotNull(text)
        assertTrue(text!!.contains("[White \"White\"]"))
        assertTrue(text.contains("[Black \"Black\"]"))
        assertTrue(text.contains("[Result \"1-0\"]"))
        assertTrue(text.contains("1. e4 e5 2. Qh5 Nc6 3. Bc4 Nf6 4. Qxf7# 1-0"))

        val read = Pgn.read(text)
        assertTrue(read is PgnRead.Ok)
        val shared = (read as PgnRead.Ok).game
        assertEquals("1-0", shared.result)
        assertEquals(listOf("e4", "e5", "Qh5", "Nc6", "Bc4", "Nf6", "Qxf7#"), shared.moves)
    }

    @Test
    fun aStoredPgnWithoutTheThreeTagsGetsThem() {
        val stored = "[Event \"Casual game\"]\n[White \"Player\"]\n\n1. e4 e5 *"
        val game = saved(5L, movesOf("e4", "e5"), stored, "*")
        val text = PgnShare.text(game)
        assertNotNull(text)
        assertTrue(text!!.contains("[White \"Player\"]"))
        assertTrue(text.contains("[Black \"Black\"]"))
        assertTrue(text.contains("[Result \"*\"]"))
        assertTrue(text.contains("1. e4 e5 *"))
    }

    @Test
    fun sharingNeverChangesTheSavedGame() {
        val stored = "[White \"Player\"]\n[Black \"Vera\"]\n[Result \"*\"]\n\n1. e4 e5 *"
        val game = saved(6L, movesOf("e4", "e5"), stored, "*")
        val movesBefore = game.moves.copyOf()
        assertNotNull(PgnShare.text(game))
        assertTrue(movesBefore.contentEquals(game.moves))
        assertEquals(stored, game.pgn)
        assertEquals("*", game.result)
        assertEquals("In progress", game.title)
        assertFalse(game.finished)
    }
}

class EndgameTest {

    @Test
    fun everyDrillIsAValidPosition() {
        assertEquals(3, Endgames.ALL.size)
        assertEquals(setOf(DrillGoal.MATE, DrillGoal.PROMOTE), Endgames.ALL.map { it.goalKind }.toSet())

        for (d in Endgames.ALL) {
            val state = GameState()
            assertTrue(d.id, state.setFen(d.fen))
            assertTrue(d.id + " must have legal moves", state.hasLegalMove())
            assertFalse(d.id + " must not already be over", PuzzleRules.isMate(state))
            assertTrue(d.limitMoves > 0)
            assertTrue(d.goal.isNotEmpty())
            assertTrue(d.name.isNotEmpty())
        }
    }

    @Test
    fun everyDrillHasALegalHintMove() {
        for (d in Endgames.ALL) {
            val state = GameState()
            assertTrue(d.id, state.setFen(d.fen))
            val before = state.toFen()
            val move = Engine(Difficulty.MEDIUM).findBestMove(state.clone())
            assertTrue(d.id + " hint must be a legal move", state.isLegal(move))
            assertEquals("the hint leaves the position alone", before, state.toFen())
        }
    }

    @Test
    fun aPromotionFinishesTheDrill() {
        val state = GameState()
        assertTrue(state.setFen("6k1/4P3/8/8/8/8/8/4K3 w - - 0 1"))
        val moves = state.legalMoves()
        var promo = 0
        for (i in 0 until moves.size) {
            if (Mv.promo(moves.moves[i]) == QUEEN) promo = moves.moves[i]
        }
        assertTrue("the pawn can promote", promo != 0)
        state.makeMove(promo)
        assertTrue(EndgameRules.finished(state, promo))
    }

    @Test
    fun aMateFinishesTheDrill() {
        val state = GameState()
        assertTrue(state.setFen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1"))
        val mate = Openings.findMove(state, "Ra8")
        assertNotNull(mate)
        state.makeMove(mate!!)
        assertTrue(EndgameRules.finished(state, mate))
    }

    @Test
    fun aQuietMoveDoesNotFinishTheDrill() {
        val state = GameState()
        val move = Openings.findMove(state, "e4")
        assertNotNull(move)
        state.makeMove(move!!)
        assertFalse(EndgameRules.finished(state, move))
    }

    @Test
    fun theBestResultIsKept() {
        var best = emptyMap<String, Int>()
        best = EndgameProgress.record(best, "queen-mate", 7)
        assertEquals(7, best["queen-mate"])
        best = EndgameProgress.record(best, "queen-mate", 9)
        assertEquals(7, best["queen-mate"])
        best = EndgameProgress.record(best, "queen-mate", 5)
        assertEquals(5, best["queen-mate"])

        val decoded = EndgameProgress.decode(EndgameProgress.encode(best))
        assertEquals(5, decoded["queen-mate"])
        assertTrue(EndgameProgress.decode("").isEmpty())
    }
}

class AchievementTest {

    @Test
    fun theSixAchievementsAreListed() {
        assertEquals(6, Achievement.ALL.size)
        assertEquals(6, Achievement.ALL.map { it.id }.toSet().size)
        for (a in Achievement.ALL) {
            assertTrue(a.title.isNotEmpty())
            assertTrue(a.condition.isNotEmpty())
        }
    }

    @Test
    fun aFirstWinOnEasyEarnsTheFirstWinOnly() {
        val earned = Achievements.fromGame(
            GameFacts(aiGame = true, won = true, difficulty = "Easy", mate = false, playerMoves = 30)
        )
        assertTrue(earned.contains(Achievement.FIRST_WIN.id))
        assertFalse(earned.contains(Achievement.HARD_WIN.id))
        assertFalse(earned.contains(Achievement.QUICK_MATE.id))
    }

    @Test
    fun aWinOnHardEarnsTheHardWin() {
        val earned = Achievements.fromGame(
            GameFacts(aiGame = true, won = true, difficulty = "Hard", mate = false, playerMoves = 30)
        )
        assertTrue(earned.contains(Achievement.FIRST_WIN.id))
        assertTrue(earned.contains(Achievement.HARD_WIN.id))
    }

    @Test
    fun aQuickMateIsReadFromThePlayersOwnMoves() {
        val quick = Achievements.fromGame(
            GameFacts(aiGame = true, won = true, difficulty = "Medium", mate = true, playerMoves = 10)
        )
        assertTrue(quick.contains(Achievement.QUICK_MATE.id))

        val slow = Achievements.fromGame(
            GameFacts(aiGame = true, won = true, difficulty = "Medium", mate = true, playerMoves = 11)
        )
        assertFalse(slow.contains(Achievement.QUICK_MATE.id))

        val lost = Achievements.fromGame(
            GameFacts(aiGame = true, won = false, difficulty = "Medium", mate = true, playerMoves = 10)
        )
        assertFalse(lost.contains(Achievement.QUICK_MATE.id))

        val local = Achievements.fromGame(
            GameFacts(aiGame = false, won = true, difficulty = "Hard", mate = true, playerMoves = 5)
        )
        assertTrue(local.isEmpty())
    }

    @Test
    fun playerMovesCountsOnlyThePlayersOwnMoves() {
        assertEquals(11, Achievements.playerMoves(21, true))
        assertEquals(10, Achievements.playerMoves(20, true))
        assertEquals(10, Achievements.playerMoves(20, false))
        assertEquals(10, Achievements.playerMoves(21, false))
    }

    @Test
    fun thePuzzleAchievementsFollowTheStoredProgress() {
        assertTrue(Achievements.fromPuzzles(PuzzleState()).isEmpty())
        assertTrue(Achievements.fromPuzzles(PuzzleState(streak = 7, best = 7)).contains(Achievement.WEEK_STREAK.id))
        assertFalse(Achievements.fromPuzzles(PuzzleState(streak = 6, best = 6)).contains(Achievement.WEEK_STREAK.id))
        assertTrue(Achievements.fromPuzzles(PuzzleState(solved = 100, best = 3)).contains(Achievement.HUNDRED_PUZZLES.id))
        assertFalse(Achievements.fromPuzzles(PuzzleState(solved = 99, best = 3)).contains(Achievement.HUNDRED_PUZZLES.id))
    }

    @Test
    fun aLearnedLineEarnsTheOpeningAchievement() {
        val opening = Openings.ALL[0]
        val playerMoves = opening.moves.indices.count { (it % 2 == 0) == opening.trainWhite }
        assertFalse(Achievements.fromOpenings(emptyMap()).contains(Achievement.LINE_LEARNED.id))
        assertFalse(
            Achievements.fromOpenings(mapOf(opening.id to playerMoves - 1)).contains(Achievement.LINE_LEARNED.id)
        )
        assertTrue(
            Achievements.fromOpenings(mapOf(opening.id to playerMoves)).contains(Achievement.LINE_LEARNED.id)
        )
    }

    @Test
    fun anAchievementKeepsTheDayItWasEarned() {
        var log = AchievementLog.award(emptyMap(), listOf(Achievement.FIRST_WIN.id), 1000L)
        assertEquals(1000L, log[Achievement.FIRST_WIN.id])

        log = AchievementLog.award(log, listOf(Achievement.FIRST_WIN.id, Achievement.HARD_WIN.id), 5000L)
        assertEquals(1000L, log[Achievement.FIRST_WIN.id])
        assertEquals(5000L, log[Achievement.HARD_WIN.id])

        val decoded = AchievementLog.decode(AchievementLog.encode(log))
        assertEquals(1000L, decoded[Achievement.FIRST_WIN.id])
        assertEquals(5000L, decoded[Achievement.HARD_WIN.id])
        assertTrue(AchievementLog.decode("").isEmpty())
        assertTrue(AchievementLog.decode("junk").isEmpty())
    }
}

class ToneTest {

    private fun crossings(samples: ShortArray): Int {
        var count = 0
        var last = 0
        for (s in samples) {
            if (s.toInt() == 0) continue
            val sign = if (s > 0) 1 else -1
            if (last != 0 && sign != last) count++
            last = sign
        }
        return count
    }

    @Test
    fun aNoteHasTheLengthItAsksFor() {
        val samples = Tone.note(440.0, 100)
        assertEquals(Tone.SAMPLE_RATE * 100 / 1000, samples.size)
        assertTrue(samples.isNotEmpty())
    }

    @Test
    fun aNoteStartsQuietAndFadesOut() {
        val samples = Tone.note(440.0, 200)
        assertTrue("starts at silence", abs(samples.first().toInt()) < 400)
        assertTrue("ends at silence", abs(samples.last().toInt()) < 400)

        val peak = samples.maxOf { abs(it.toInt()) }
        assertTrue("never louder than the amplitude", peak <= (Tone.AMPLITUDE * Short.MAX_VALUE).toInt() + 2)
        assertTrue("and it does sound", peak > 2000)
    }

    @Test
    fun aHigherPitchCrossesZeroMoreOften() {
        val low = Tone.note(220.0, 200)
        val high = Tone.note(880.0, 200)
        assertTrue(crossings(high) > crossings(low) * 2)
    }

    @Test
    fun aPhraseIsTheNotesOneAfterAnother() {
        val phrase = Tone.phrase(listOf(Note(660.0, 100), Note(880.0, 150)))
        assertEquals(Tone.SAMPLE_RATE * 250 / 1000, phrase.size)

        val first = Tone.note(660.0, 100)
        assertEquals(first[10], phrase[10])
    }

    @Test
    fun thePuzzleSolvedToneIsAShortRisingPhrase() {
        val solved = Sounds.samples(SoundEvent.PUZZLE_SOLVED)
        assertEquals(Tone.SAMPLE_RATE * 260 / 1000, solved.size)
        assertTrue("starts quiet", abs(solved.first().toInt()) < 400)
        assertTrue("ends quiet", abs(solved.last().toInt()) < 400)

        val firstNote = Tone.note(784.0, 100).size
        val first = solved.copyOfRange(0, firstNote)
        val second = solved.copyOfRange(firstNote, solved.size)
        assertTrue("the second note is higher than the first", crossings(second) > crossings(first))
    }

    @Test
    fun thePuzzleMissToneIsLow() {
        val miss = Sounds.samples(SoundEvent.PUZZLE_MISS)
        val move = Sounds.samples(SoundEvent.MOVE)
        assertEquals(Tone.SAMPLE_RATE * 120 / 1000, miss.size)
        assertTrue("a miss sounds lower than a move", crossings(miss) < crossings(move))
        assertTrue("it ends quiet", abs(miss.last().toInt()) < 400)
    }
}

class MarksTest {

    @Test
    fun aSquareCyclesPlanThreatAndOff() {
        val marks = BoardMarks()
        assertEquals(0, marks.cell(27))
        assertEquals(1, marks.toggleSquare(27))
        assertEquals(1, marks.cell(27))
        assertEquals(2, marks.toggleSquare(27))
        assertEquals(2, marks.cell(27))
        assertEquals(0, marks.toggleSquare(27))
        assertEquals(0, marks.cell(27))
        assertTrue(marks.isEmpty())
    }

    @Test
    fun oneSquareDoesNotTouchItsNeighbour() {
        val marks = BoardMarks()
        marks.toggleSquare(12)
        marks.toggleSquare(13)
        marks.toggleSquare(13)
        marks.toggleSquare(13)
        assertEquals(1, marks.cell(12))
        assertEquals(0, marks.cell(13))
        assertEquals(0, marks.cell(11))
    }

    @Test
    fun anOffBoardSquareIsIgnored() {
        val marks = BoardMarks()
        assertEquals(0, marks.toggleSquare(-1))
        assertEquals(0, marks.toggleSquare(64))
        assertEquals(0, marks.cell(100))
        assertTrue(marks.isEmpty())
    }

    @Test
    fun anArrowIsDrawnThenRemoved() {
        val marks = BoardMarks()
        assertTrue(marks.toggleArrow(52, 36))
        assertEquals(1, marks.arrowCount)
        assertEquals(52, marks.arrowFrom(0))
        assertEquals(36, marks.arrowTo(0))
        assertFalse(marks.toggleArrow(52, 36))
        assertEquals(0, marks.arrowCount)
        assertTrue(marks.isEmpty())
    }

    @Test
    fun theOppositeArrowIsItsOwnArrow() {
        val marks = BoardMarks()
        assertTrue(marks.toggleArrow(12, 28))
        assertTrue(marks.toggleArrow(28, 12))
        assertEquals(2, marks.arrowCount)
        assertEquals(28, marks.arrowFrom(1))
        assertEquals(12, marks.arrowTo(1))
    }

    @Test
    fun sameSquareAndOffBoardArrowsAreIgnored() {
        val marks = BoardMarks()
        assertFalse(marks.toggleArrow(10, 10))
        assertFalse(marks.toggleArrow(-1, 10))
        assertFalse(marks.toggleArrow(10, 64))
        assertEquals(0, marks.arrowCount)
        assertTrue(marks.isEmpty())
    }

    @Test
    fun squaresAndArrowsLiveSideBySide() {
        val marks = BoardMarks()
        marks.toggleSquare(12)
        marks.toggleSquare(12)
        marks.toggleArrow(12, 28)
        assertEquals(2, marks.cell(12))
        assertEquals(1, marks.arrowCount)
        assertFalse(marks.isEmpty())
        assertFalse(marks.toggleArrow(12, 28))
        assertEquals(0, marks.arrowCount)
        assertFalse(marks.isEmpty())
        marks.toggleSquare(12)
        assertTrue(marks.isEmpty())
    }

    @Test
    fun clearWipesEverything() {
        val marks = BoardMarks()
        marks.toggleSquare(4)
        marks.toggleSquare(5)
        marks.toggleArrow(4, 12)
        marks.toggleArrow(5, 13)
        marks.clear()
        assertTrue(marks.isEmpty())
        assertEquals(0, marks.cell(4))
        assertEquals(0, marks.cell(5))
        assertEquals(0, marks.arrowCount)
    }

    @Test
    fun theBoardGetsCopiesNotTheLiveLists() {
        val marks = BoardMarks()
        marks.toggleSquare(60)
        marks.toggleArrow(52, 36)
        val cells = marks.cellsCopy()
        val arrows = marks.arrowsCopy()
        marks.toggleSquare(60)
        marks.toggleSquare(60)
        marks.toggleArrow(52, 36)
        assertEquals(1, cells[60])
        assertEquals(2, arrows.size)
        assertEquals(0, marks.cell(60))
        assertEquals(0, marks.arrowCount)
    }
}

class HapticsTest {

    @Test
    fun aMoveAndACaptureBuzzDifferently() {
        Haptics.enabled = true
        try {
            val move = Haptics.feedbackFor(false)
            val capture = Haptics.feedbackFor(true)
            assertEquals(HapticFeedbackConstants.KEYBOARD_TAP, move)
            assertEquals(HapticFeedbackConstants.LONG_PRESS, capture)
            assertTrue("a capture does not buzz like a move", move != capture)
        } finally {
            Haptics.enabled = true
        }
    }

    @Test
    fun theVibrationSwitchOffGivesNoBuzz() {
        Haptics.enabled = false
        try {
            assertTrue("nothing buzzes on a move", Haptics.feedbackFor(false) == null)
            assertTrue("nothing buzzes on a capture", Haptics.feedbackFor(true) == null)
        } finally {
            Haptics.enabled = true
        }
    }
}
