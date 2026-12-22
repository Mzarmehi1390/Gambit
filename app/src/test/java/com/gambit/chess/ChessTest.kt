package com.gambit.chess

import com.gambit.chess.game.BLACK
import com.gambit.chess.game.Difficulty
import com.gambit.chess.game.Engine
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
