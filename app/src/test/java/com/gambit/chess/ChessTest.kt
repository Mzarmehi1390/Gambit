package com.gambit.chess

import com.gambit.chess.game.BLACK
import com.gambit.chess.game.GameState
import com.gambit.chess.game.KING
import com.gambit.chess.game.Mv
import com.gambit.chess.game.PAWN
import com.gambit.chess.game.QUEEN
import com.gambit.chess.game.ROOK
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

    @Test
    fun startPositionHasTwentyMoves() {
        val game = GameState()
        assertEquals(20, game.legalMoves().size)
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
        assertTrue(
            game.setFen("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1")
        )
        assertEquals(48L, perft(game, 1))
        assertEquals(2039L, perft(game, 2))
    }

    @Test
    fun kingSideCastlingMovesTheRook() {
        val game = GameState()
        assertTrue(game.setFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1"))
        val moves = game.legalMoves()
        val castle = (0 until moves.size)
            .map { moves.moves[it] }
            .firstOrNull { Mv.flag(it) == Mv.CASTLE_K }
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
        // black rook on f8 attacks f1, the square the king must cross
        assertTrue(game.setFen("4kr2/8/8/8/8/8/8/R3K2R w KQ - 0 1"))
        val moves = game.legalMoves()
        val castle = (0 until moves.size).any { Mv.flag(moves.moves[it]) == Mv.CASTLE_K }
        assertFalse("castling through an attacked square must be illegal", castle)
    }

    @Test
    fun enPassantCaptureRemovesThePawn() {
        val game = GameState()
        assertTrue(game.setFen("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1"))
        val moves = game.legalMoves()
        val ep = (0 until moves.size)
            .map { moves.moves[it] }
            .firstOrNull { Mv.flag(it) == Mv.EN_PASSANT }
        assertNotNull("en passant should be available", ep)
        game.makeMove(ep!!)
        assertEquals(0, game.board[35])
        assertEquals(0, game.board[43])
    }

    @Test
    fun promotionCreatesAQueen() {
        val game = GameState()
        assertTrue(game.setFen("8/P6k/8/8/8/8/7K/8 w - - 0 1"))
        val moves = game.legalMoves()
        val promo = (0 until moves.size)
            .map { moves.moves[it] }
            .firstOrNull { Mv.promo(it) == QUEEN }
        assertNotNull(promo)
        game.makeMove(promo!!)
        assertEquals(QUEEN or WHITE, game.board[56])
    }

    @Test
    fun checkmateIsDetected() {
        val game = GameState()
        // fool's mate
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
        val moves = game.legalMoves()
        for (i in 0 until moves.size) {
            game.makeMove(moves.moves[i])
            game.unmakeMove()
        }
        assertEquals(before, game.toFen())
    }
}

class ChessEngineTest {

    private fun movesFromFen(fen: String): List<Int> {
        val game = GameState()
        assertTrue(game.setFen(fen))
        val moves = game.legalMoves()
        return (0 until moves.size).map { moves.moves[it] }
    }

    @Test
    fun engineTakesTheFreeQueen() {
        val game = GameState()
        assertTrue(game.setFen("4k3/8/8/3q4/4P3/8/8/4K3 w - - 0 1"))
        val best = com.gambit.chess.game.Engine(com.gambit.chess.game.Difficulty.MEDIUM).findBestMove(game)
        assertEquals(28, Mv.from(best))
        assertEquals(35, Mv.to(best))
    }

    @Test
    fun engineFindsMateInOne() {
        val game = GameState()
        assertTrue(game.setFen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1"))
        val best = com.gambit.chess.game.Engine(com.gambit.chess.game.Difficulty.MEDIUM).findBestMove(game)
        game.makeMove(best)
        assertTrue(game.inCheck(BLACK))
        assertFalse(game.hasLegalMove())
    }

    @Test
    fun engineAlwaysReturnsALegalMove() {
        val game = GameState()
        val engine = com.gambit.chess.game.Engine(com.gambit.chess.game.Difficulty.HARD)
        var plies = 0
        while (plies < 24 && game.hasLegalMove()) {
            val move = engine.findBestMove(game)
            assertTrue("engine returned a move that is not legal", movesFromFen(game.toFen()).contains(move))
            game.makeMove(move)
            plies++
        }
        assertTrue(plies > 0)
    }

    @Test
    fun sanUsesDisambiguation() {
        val game = GameState()
        assertTrue(game.setFen("4k3/8/8/8/8/8/8/R3K2R w KQ - 0 1"))
        val moves = game.legalMoves()
        val notations = (0 until moves.size).map { san(game, moves.moves[it]) }
        assertTrue(notations.contains("O-O"))
        assertTrue(notations.contains("O-O-O"))
    }

    private fun assertNotEqualsFen(a: String, b: String) {
        if (a == b) throw AssertionError("expected different positions")
    }

    @Test
    fun captureAndUndoRestoreTheBoard() {
        val game = GameState()
        assertTrue(game.setFen("4k3/8/8/3q4/4P3/8/8/4K3 w - - 0 1"))
        val before = game.toFen()
        val capture = game.legalMoves().let { list ->
            (0 until list.size).map { list.moves[it] }.first { Mv.to(it) == 35 }
        }
        game.makeMove(capture)
        assertEquals(0, game.board[35])
        assertEquals(PAWN or WHITE, game.board[35])
        assertNotEqualsFen(before, game.toFen())
        game.unmakeMove()
        assertEquals(before, game.toFen())
        assertEquals(QUEEN or BLACK, game.board[35])
        assertEquals(PAWN or WHITE, game.board[28])
    }
}
