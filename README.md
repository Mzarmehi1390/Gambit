# Gambit — Chess

A complete Android chess game: play a friend on one device, or take on the engine at
Easy, Medium or Hard. Custom board, professionally drawn pieces and icons, no UI framework
— every pixel is drawn on a Canvas.

## What's inside

**Rules** — full legal move generation: castling, en passant, promotion, check,
checkmate, stalemate, the fifty-move rule, threefold repetition and insufficient
material. Moves are written in standard algebraic notation (SAN) in the move strip, and
positions import and export as FEN.

**Engine** — alpha-beta negamax with iterative deepening, quiescence search,
MVV-LVA capture ordering, killer and history heuristics, piece-square tables and a
bishop-pair bonus. It runs on its own thread, so the board never blocks.

| Level  | Search depth | Time budget | Personality                     |
|--------|--------------|-------------|---------------------------------|
| Easy   | 2 ply        | 0.4 s       | Plays loose, misses tactics     |
| Medium | 4 ply        | 1.1 s       | Solid club level                |
| Hard   | 7 ply        | 2.6 s       | Deep, tactical, punishes errors |

**Interface** — tap or drag pieces, legal-move dots, last-move and check highlights,
animated moves, in-board promotion picker, hint arrow, undo, board flip, captured
pieces with material count, resignation and a result card with instant rematch.

**Assets** — interface icons from [Lucide](https://lucide.dev) (ISC) and the Cburnett
Staunton piece set (CC BY-SA 3.0), both shipped as vector drawables. See
[ATTRIBUTION.md](ATTRIBUTION.md).

## Project layout

```
app/src/main/java/com/gambit/chess/
  MainActivity.kt          screen, game flow, dialogs, engine threading
  game/Chess.kt            board representation, move generation, SAN, FEN
  game/Engine.kt           search and evaluation
  ui/Theme.kt              palette, dp helpers, text and shape builders
  ui/PieceArt.kt           piece rendering, rasterised once then scaled
  ui/BoardView.kt          board rendering, touch, drag, animation, promotion
  ui/Widgets.kt            backdrop, avatar, captured pieces, icon buttons
app/src/test/java/com/gambit/chess/
  ChessTest.kt             rules, perft and engine tests
```

## Tests

```bash
gradle testDebugUnitTest
```

The suite covers perft node counts for the start position and Kiwipete, castling
legality (including castling through check), en passant, promotion, checkmate,
stalemate, insufficient material, FEN round-trips, SAN disambiguation, make/unmake
integrity and engine move legality.

## Build

Requires JDK 17 and the Android SDK (compileSdk 34).

```bash
gradle assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

### Build on GitHub Actions

`.github/workflows/build.yml` runs the unit tests, assembles the debug APK on every push
to `main` and attaches it to the run as the `gambit-debug-apk` artifact — open the run,
scroll to Artifacts, download and install it on the phone.

## Install

Enable "install unknown apps" for your file manager or browser, copy the APK to the
device and open it. Android 5.0 or newer.

