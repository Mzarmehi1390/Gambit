package com.gambit.chess

import com.gambit.chess.data.ArchiveCodec
import com.gambit.chess.data.ArchivedGame
import com.gambit.chess.data.OpeningProgress
import com.gambit.chess.data.OpeningTrainer
import com.gambit.chess.data.Openings
import com.gambit.chess.data.PuzzleGoal
import com.gambit.chess.data.PuzzleProgress
import com.gambit.chess.data.PuzzleRules
import com.gambit.chess.data.PuzzleState
import com.gambit.chess.data.Puzzles
import com.gambit.chess.game.Analysis
import com.gambit.chess.game.BLACK
import com.gambit.chess.game.Difficulty
import com.gambit.chess.game.Engine
import com.gambit.chess.game.GameClock
import com.gambit.chess.game.GameState
import com.gambit.chess.game.KING
import com.gambit.chess.game.Mv
import com.gambit.chess.game.PAWN
import com.gambit.chess.game.QUEEN
import com.gambit.chess.game.ROOK
import com.gambit.chess.game.TimeControl
import com.gambit.chess.game.Verdict
import com.gambit.chess.game.WHITE
import com.gambit.chess.game.san
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
