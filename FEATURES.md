# Feature matrix

An honest comparison against the two platforms that set the bar: Chess.com and Lichess.
Status is only ever **Done** when the feature exists in this repository and, where it is
logic, is covered by a test. Nothing here is simulated.

## Gameplay

| Capability | Gambit | Chess.com | Lichess | Status |
|---|---|---|---|---|
| Full legal rules (castling, en passant, promotion, draws) | Yes | Yes | Yes | Done — perft-verified |
| Two players on one device | Yes | — | — | Done |
| Computer opponent, several strengths | 3 levels | Many | Many | Done |
| Move list in SAN, undo, board flip, hint, resign | Yes | Yes | Yes | Done |
| FEN import/export | Yes | Yes | Yes | Done |
| PGN export | Yes (clipboard) | Yes | Yes | Done |
| Time controls and clocks | Yes — 1+0, 3+2, 10+0, no clock | Yes | Yes | Done |
| Saved games, resume | Yes — local library | Yes | Yes | Done |
| Board and piece themes | Yes — 3 boards, 2 piece renderings, 5 materials | Many | Many | Done |
| 3D board, 2D fallback | Yes — OpenGL ES 2.0, same game state | Yes (3D boards) | Yes (3D boards) | Done — 2D view is the fallback |
| Chess variants (960, atomic, …) | No | Yes | Yes | Not planned for v1 |
| Online multiplayer, private rooms, friend challenges | No | Yes | Yes | Needs infrastructure |
| Spectator mode | No | Yes | Yes | Needs infrastructure |

## Competitive systems

| Capability | Gambit | Status |
|---|---|---|
| Elo rating, matchmaking | No | Needs a server and accounts |
| Global leaderboards, rankings | No | Needs a server |
| Tournaments, clubs, teams | No | Needs a server |
| Achievements, seasonal challenges | No | Planned (local achievements are feasible) |

## Chess intelligence

| Capability | Gambit | Status |
|---|---|---|
| Engine analysis of a position | Yes — the same engine that plays | Done |
| Move classification (blunder / mistake / inaccuracy) | Yes — best move versus played move at the same depth | Done — tested |
| Evaluation bar and game review | Yes — per-ply review, accuracy per side | Done |
| Daily puzzles, tactics | Yes — 11 bundled positions, daily streak | Done |
| Opening trainer | Yes — 4 lines, out-of-theory detection | Done |
| Opening explorer | No — needs an opening database | Not planned for v1 |
| Endgame drills | No | Planned — bundled position sets |
| Coaching, adaptive difficulty | No | Planned after move classification |

## Performance

These are native-Android concerns, not web ones, so Lighthouse, CLS, INP and LCP do not
apply and were not run. What was measured or engineered instead:

- **Engine off the UI thread.** Search runs on a worker `Thread`; the board stays
  interactive while the engine thinks. Stale results are discarded with a generation
  counter, so undo or restart during a search cannot apply an old move.
- **Board redraws allocate nothing per frame.** Squares and sheen are rendered once into a
  bitmap per board size; the check glow shader and hint arrow are rebuilt only when the
  square or cell size changes.
- **Pieces are rasterised once.** Each of the twelve vector pieces is drawn into a bitmap
  at a canonical resolution and afterwards only scaled, so no vector path is re-evaluated
  during play.
- **Icons are platform drawables**, tinted at runtime, with no per-frame path building.
- **No dependencies** beyond JUnit for tests: the APK carries only the app itself.

## What this repository does not do

Online play, ratings, matchmaking, tournaments, messaging, accounts and any form of
server-backed sync are absent. They need a backend, a data model and an identity system
that do not exist yet — implementing them honestly is a project of its own, not a screen.
