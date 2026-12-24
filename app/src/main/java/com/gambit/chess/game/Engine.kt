package com.gambit.chess.game

import kotlin.random.Random

enum class Difficulty(val title: String, val blurb: String, val depth: Int, val budgetMs: Long, val noise: Int, val blunder: Float) {
    EASY("Easy", "Plays fast, misses tactics", 2, 420L, 150, 0.14f),
    MEDIUM("Medium", "Solid club level", 4, 1100L, 0, 0f),
    HARD("Hard", "Deep search, sharp tactics", 7, 2600L, 0, 0f)
}

class ScoredMove(val move: Int, val score: Int)

class Engine(
    private val difficulty: Difficulty,
    private val rng: Random = Random.Default,
    private val cancelCheck: (() -> Boolean)? = null
) {

    private val st = GameState()
    private var deadline = 0L
    private var timeUp = false
    private var nodes = 0
    private var lastScore = 0
    private val killers = Array(96) { IntArray(2) }
    private val history = IntArray(64 * 64)

    /** Set by [cancel] to stop the running search early and keep its last finished depth. */
    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    private fun isCancelled(): Boolean = cancelled || (cancelCheck?.invoke() ?: false)

    fun findBestMove(pos: GameState): Int {
        prepare(pos, difficulty.budgetMs)
        if (isCancelled()) return 0
        val roots = st.legalMoves()
        if (roots.size == 0) return 0
        if (roots.size == 1) return roots.moves[0]

        if (difficulty == Difficulty.EASY) {
            if (rng.nextFloat() < difficulty.blunder) return roots.moves[rng.nextInt(roots.size)]
            return easyMove(roots)
        }
        return deepen(roots, difficulty.depth)
    }

    /**
     * Deterministic shallow search used by the game review and the puzzle check.
     * Same search as play, with no randomness and a caller-chosen depth and budget.
     */
    fun search(pos: GameState, depth: Int, budgetMs: Long): ScoredMove {
        prepare(pos, budgetMs)
        if (isCancelled()) return ScoredMove(0, 0)
        val roots = st.legalMoves()
        if (roots.size == 0) return ScoredMove(0, 0)
        if (roots.size == 1) {
            st.makeMove(roots.moves[0])
            val sc = -quiesce(-INF, INF, 1)
            st.unmakeMove()
            return ScoredMove(roots.moves[0], sc)
        }
        val move = deepen(roots, depth)
        return ScoredMove(move, lastScore)
    }

    /**
     * Scores every legal move at the same depth, so the review can compare the move
     * that was played with the best one in the position on the same scale.
     */
    fun rootScores(pos: GameState, depth: Int, budgetMs: Long): List<ScoredMove> {
        prepare(pos, budgetMs)
        if (isCancelled()) return emptyList()
        val roots = st.legalMoves()
        val out = ArrayList<ScoredMove>(roots.size)
        for (i in 0 until roots.size) {
            if (isCancelled()) break
            val m = roots.moves[i]
            if (!st.isLegal(m)) continue
            st.makeMove(m)
            val sc = -negamax(depth - 1, -INF, INF, 1)
            st.unmakeMove()
            if (timeUp || isCancelled()) break
            out.add(ScoredMove(m, sc))
        }
        return out
    }

    /** Static evaluation from White's point of view, in centipawns. */
    fun staticEval(pos: GameState): Int {
        st.copyFrom(pos)
        val score = evaluate()
        return if (st.side == WHITE) score else -score
    }

    private fun prepare(pos: GameState, budgetMs: Long) {
        st.copyFrom(pos)
        nodes = 0
        timeUp = false
        lastScore = 0
        deadline = System.currentTimeMillis() + budgetMs
        for (k in killers) {
            k[0] = 0
            k[1] = 0
        }
        history.fill(0)
    }

    private fun deepen(roots: MoveList, maxDepth: Int): Int {
        var best = roots.moves[0]
        var list = roots.toList()

        for (depth in 1..maxDepth) {
            if (isCancelled()) break
            var alpha = -INF
            var iterBest = -INF
            var iterMove = best
            list = bestFirst(list, best)
            for (m in list) {
                if (isCancelled()) break
                if (!st.isLegal(m)) continue
                st.makeMove(m)
                val sc = -negamax(depth - 1, -INF, -alpha, 1)
                st.unmakeMove()
                if (timeUp) break
                if (sc > iterBest) {
                    iterBest = sc
                    iterMove = m
                }
                if (sc > alpha) alpha = sc
            }
            if (timeUp) break
            if (iterBest == -INF) break
            best = iterMove
            lastScore = iterBest
            if (iterBest > MATE - 1000) break
        }

        return best
    }

    private fun easyMove(roots: MoveList): Int {
        val cand = ArrayList<Int>(roots.size)
        val vals = ArrayList<Int>(roots.size)
        var bestVal = -INF
        for (i in 0 until roots.size) {
            if (isCancelled()) break
            val m = roots.moves[i]
            st.makeMove(m)
            val v = -negamax(1, -INF, INF, 1)
            st.unmakeMove()
            cand.add(m)
            vals.add(v)
            if (v > bestVal) bestVal = v
        }
        if (cand.isEmpty()) return roots.moves[0]
        val pool = ArrayList<Int>()
        for (i in cand.indices) if (vals[i] >= bestVal - difficulty.noise) pool.add(cand[i])
        return if (pool.isEmpty()) cand[0] else pool[rng.nextInt(pool.size)]
    }

    private fun bestFirst(list: List<Int>, best: Int): List<Int> {
        if (list.isEmpty() || list[0] == best) return list
        val out = ArrayList<Int>(list.size)
        out.add(best)
        for (m in list) if (m != best) out.add(m)
        return out
    }

    private fun negamax(depth: Int, alpha0: Int, beta: Int, ply: Int): Int {
        if ((nodes and 255) == 0) {
            if (isCancelled()) {
                timeUp = true
                return 0
            }
            if ((nodes and 1023) == 0 && System.currentTimeMillis() > deadline) timeUp = true
        }
        if (timeUp) return 0
        nodes++

        if (depth <= 0) return quiesce(alpha0, beta, ply)

        val inCheck = st.inCheck(st.side)
        if (inCheck && ply > 40) return quiesce(alpha0, beta, ply)
        val d = if (inCheck) depth + 1 else depth

        val moves = MoveList()
        st.generateMoves(moves)
        val ordered = order(moves, ply)

        var alpha = alpha0
        var best = -INF
        var legal = 0

        for (m in ordered) {
            if (!st.isLegal(m)) continue
            legal++
            st.makeMove(m)
            val sc = -negamax(d - 1, -beta, -alpha, ply + 1)
            st.unmakeMove()
            if (timeUp) return 0
            if (sc > best) best = sc
            if (sc > alpha) alpha = sc
            if (alpha >= beta) {
                if (!isCapture(m)) {
                    if (ply < killers.size) {
                        if (killers[ply][0] != m) {
                            killers[ply][1] = killers[ply][0]
                            killers[ply][0] = m
                        }
                    }
                    history[(Mv.from(m) shl 6) or Mv.to(m)] += d * d
                }
                break
            }
        }

        if (legal == 0) return if (inCheck) -MATE + ply else 0
        return best
    }

    private fun quiesce(alpha0: Int, beta: Int, ply: Int): Int {
        if ((nodes and 255) == 0) {
            if (isCancelled()) {
                timeUp = true
                return 0
            }
            if ((nodes and 1023) == 0 && System.currentTimeMillis() > deadline) timeUp = true
        }
        if (timeUp) return 0
        nodes++

        var alpha = alpha0
        val stand = evaluate()
        if (stand >= beta) return beta
        if (stand > alpha) alpha = stand
        if (ply > 48) return alpha

        val caps = MoveList()
        st.generateMoves(caps, true)
        val ordered = order(caps, ply)
        for (m in ordered) {
            if (!st.isLegal(m)) continue
            st.makeMove(m)
            val sc = -quiesce(-beta, -alpha, ply + 1)
            st.unmakeMove()
            if (timeUp) return 0
            if (sc >= beta) return beta
            if (sc > alpha) alpha = sc
        }
        return alpha
    }

    private fun isCapture(m: Int): Boolean =
        st.board[Mv.to(m)] != EMPTY || Mv.flag(m) == Mv.EN_PASSANT

    private fun order(moves: MoveList, ply: Int): IntArray {
        val n = moves.size
        val arr = IntArray(n)
        val scores = IntArray(n)
        for (i in 0 until n) {
            val m = moves.moves[i]
            arr[i] = m
            val from = Mv.from(m)
            val to = Mv.to(m)
            val victim = st.board[to]
            var s: Int
            if (victim != EMPTY) {
                s = 100000 + GameState.VALUE[typeOf(victim)] * 8 - GameState.VALUE[typeOf(st.board[from])]
            } else if (Mv.flag(m) == Mv.EN_PASSANT) {
                s = 100000 + 100 * 8 - 100
            } else {
                s = if (ply < killers.size && killers[ply][0] == m) 80000
                else if (ply < killers.size && killers[ply][1] == m) 70000
                else history[(from shl 6) or to]
            }
            if (Mv.promo(m) != 0) s += 90000 + GameState.VALUE[Mv.promo(m)]
            scores[i] = s
        }

        for (i in 1 until n) {
            val key = arr[i]
            val ks = scores[i]
            var j = i - 1
            while (j >= 0 && scores[j] < ks) {
                arr[j + 1] = arr[j]
                scores[j + 1] = scores[j]
                j--
            }
            arr[j + 1] = key
            scores[j + 1] = ks
        }
        return arr
    }

    private fun evaluate(): Int {
        var score = 0
        var whiteBishops = 0
        var blackBishops = 0
        for (sq in 0..63) {
            val p = st.board[sq]
            if (p == EMPTY) continue
            val t = typeOf(p)
            val white = colorOf(p) == WHITE
            val v = GameState.VALUE[t] + PST[t][if (white) sq xor 56 else sq]
            if (t == BISHOP) {
                if (white) whiteBishops++ else blackBishops++
            }
            score += if (white) v else -v
        }
        if (whiteBishops >= 2) score += 28
        if (blackBishops >= 2) score -= 28
        return if (st.side == WHITE) score else -score
    }

    companion object {
        const val INF = 1_000_000
        const val MATE = 900_000

        private val PST = arrayOf(
            IntArray(64),
            intArrayOf(
                0, 0, 0, 0, 0, 0, 0, 0,
                50, 50, 50, 50, 50, 50, 50, 50,
                10, 10, 20, 30, 30, 20, 10, 10,
                5, 5, 10, 25, 25, 10, 5, 5,
                0, 0, 0, 20, 20, 0, 0, 0,
                5, -5, -10, 0, 0, -10, -5, 5,
                5, 10, 10, -20, -20, 10, 10, 5,
                0, 0, 0, 0, 0, 0, 0, 0
            ),
            intArrayOf(
                -50, -40, -30, -30, -30, -30, -40, -50,
                -40, -20, 0, 0, 0, 0, -20, -40,
                -30, 0, 10, 15, 15, 10, 0, -30,
                -30, 5, 15, 20, 20, 15, 5, -30,
                -30, 0, 15, 20, 20, 15, 0, -30,
                -30, 5, 10, 15, 15, 10, 5, -30,
                -40, -20, 0, 5, 5, 0, -20, -40,
                -50, -40, -30, -30, -30, -30, -40, -50
            ),
            intArrayOf(
                -20, -10, -10, -10, -10, -10, -10, -20,
                -10, 0, 0, 0, 0, 0, 0, -10,
                -10, 0, 5, 10, 10, 5, 0, -10,
                -10, 5, 5, 10, 10, 5, 5, -10,
                -10, 0, 10, 10, 10, 10, 0, -10,
                -10, 10, 10, 10, 10, 10, 10, -10,
                -10, 5, 0, 0, 0, 0, 5, -10,
                -20, -10, -10, -10, -10, -10, -10, -20
            ),
            intArrayOf(
                0, 0, 0, 0, 0, 0, 0, 0,
                5, 10, 10, 10, 10, 10, 10, 5,
                -5, 0, 0, 0, 0, 0, 0, -5,
                -5, 0, 0, 0, 0, 0, 0, -5,
                -5, 0, 0, 0, 0, 0, 0, -5,
                -5, 0, 0, 0, 0, 0, 0, -5,
                -5, 0, 0, 0, 0, 0, 0, -5,
                0, 0, 0, 5, 5, 0, 0, 0
            ),
            intArrayOf(
                -20, -10, -10, -5, -5, -10, -10, -20,
                -10, 0, 0, 0, 0, 0, 0, -10,
                -10, 0, 5, 5, 5, 5, 0, -10,
                -5, 0, 5, 5, 5, 5, 0, -5,
                0, 0, 5, 5, 5, 5, 0, -5,
                -10, 5, 5, 5, 5, 5, 0, -10,
                -10, 0, 5, 0, 0, 0, 0, -10,
                -20, -10, -10, -5, -5, -10, -10, -20
            ),
            intArrayOf(
                -30, -40, -40, -50, -50, -40, -40, -30,
                -30, -40, -40, -50, -50, -40, -40, -30,
                -30, -40, -40, -50, -50, -40, -40, -30,
                -30, -40, -40, -50, -50, -40, -40, -30,
                -20, -30, -30, -40, -40, -30, -30, -20,
                -10, -20, -20, -20, -20, -20, -20, -10,
                20, 20, 0, 0, 0, 0, 20, 20,
                20, 30, 10, 0, 0, 10, 30, 20
            )
        )
    }
}
