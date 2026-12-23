# Gambit — Chess

A complete Android chess game: a home screen, a mode screen, and the game itself — play a
friend on one device, or take on the engine at Easy, Medium or Hard, with real clocks.
Plus a daily puzzle, an opening trainer, a game review, a local library and board themes.

## The screens

| Screen | What it does |
|---|---|
| **Home** | Stats, the way in to every mode, and the quick links to train, the library and themes |
| **New game** | Opponent (two players or computer), difficulty, colour, time control and board |
| **Game** | Board (2D or 3D), clocks, pause, move strip, hint, undo, flip, resign, result card |
| **Analysis** | Free board for both sides, evaluation bar, engine's best move, FEN to and from the clipboard |
| **Endgames** | Queen, rook and pawn drills against the engine, with a move limit and a best result — on the 2D or the 3D board |
| **Achievements** | Six local achievements: earned ones with their date, locked ones with their condition |
| **Review** | Evaluation bar, engine's best move, verdict for every move, accuracy per side — on the 2D or the 3D board |
| **Puzzles** | One daily tactic, streak counter, hint, solution — on the 2D or the 3D board |
| **Openings** | Four book lines, the app plays the other side, out-of-theory detection |
| **Library** | Every finished or unfinished game, replay in review or resume; import a PGN from the clipboard, share a saved game as PGN, open a saved game on the analysis board |
| **Themes** | Three board palettes, two piece renderings, coordinates, sound and vibration switches, live preview |

## What's inside

**Rules** — full legal move generation: castling, en passant, promotion, check,
checkmate, stalemate, the fifty-move rule, threefold repetition and insufficient
material. Moves are written in standard algebraic notation (SAN), positions import and
export as FEN, and finished games export as PGN.

**Engine** — alpha-beta negamax with iterative deepening, quiescence search,
MVV-LVA capture ordering, killer and history heuristics, piece-square tables and a
bishop-pair bonus. It runs on its own thread, so the board never blocks.

| Level  | Search depth | Time budget | Personality                     |
|--------|--------------|-------------|---------------------------------|
| Easy   | 2 ply        | 0.4 s       | Plays loose, misses tactics     |
| Medium | 4 ply        | 1.1 s       | Solid club level                |
| Hard   | 7 ply        | 2.6 s       | Deep, tactical, punishes errors |

**Clocks** — bullet 1+0, blitz 3+2, rapid 10+0 or no clock. Only the side to move is
charged, the increment arrives with the move, the clock pauses while the engine thinks,
and a flag ends the game. A Pause pill on the game screen stops both clocks and locks
the board for as long as it is on: the pill turns into Resume, a paused game can be
neither moved nor flagged, and resuming hands the clock back to the side to move with
the increments exactly as they were. Pausing is only offered while a game is running and
the engine is not thinking.

**Review** — the same engine scores every position of a finished game. Each move is
compared with the best move found on the same scale and classified as best, good,
inaccuracy, mistake or blunder; the screen shows an evaluation bar, the best move and the
accuracy per side. Analysis runs on a worker thread with a cancel button.

**Puzzles** — a bundled set of mate-in-one, mate-in-two and material-win positions, one
per local day. A hint after the first miss, the solution after the second; the streak
counts consecutive days and resets when a day is missed. A Past puzzles button opens the
archive of the last thirty days, newest first: a card per day with its date, the puzzle's
theme and its goal in one line, and a tick on the days that were solved. Tapping a card
opens that day's puzzle on the board in practice mode, answered exactly like the daily
one, and a small local log keeps the solved days within the window.

**Openings** — the Italian Game, the Sicilian Najdorf, the Queen's Gambit Declined and the
King's Indian, each with a note per move. The app plays the other side; leaving the book
is reported with the move that was expected.

**Interface** — tap or drag pieces, legal-move dots, last-move and check highlights,
animated moves, in-board promotion picker, hint arrow, undo, board flip, captured pieces
with material count and a result card. The result card's Swap sides button starts a
rematch with the same opponent, difficulty and time control but the other colour — the
board flipped in a two-player game. A Coordinates switch in the Themes screen hides or
shows the file and rank letters along the edge of the 2D board; the choice is stored on
the device and the board repaints as soon as the switch changes.

**3D board** — the cube button in the game header swaps the board for an OpenGL ES
rendering of the same position: a lit board with a bevelled frame and volumetric Staunton
pieces (five surfaces of revolution, the knight swept along a curved spine). Selection,
legal-move markers, the last move and check are painted onto the board surface. Both
boards read the same `GameState`, so switching never touches the game, the clocks or the
engine; the choice is remembered, and the switch is hidden when the device has no
OpenGL ES 2.0. Dragging where there is no piece orbits the board, two fingers zoom it,
a double tap returns to the default three-quarter view, and the flip button orbits to the
other side. Pitch stays between 35° and 80° and the zoom between its near and far limit,
so the board can never be turned over. The Review and Puzzles screens carry the same cube
button: the review steps through the positions on the 3D board with the evaluation bar and
the verdicts unchanged, a puzzle takes its moves on it, and switching in the middle of a
review or a puzzle keeps the ply, the misses and the position.

**PGN import** — the Library screen has an Import button: paste a PGN text from the
clipboard and its moves are read in SAN, replayed from the start position and opened in
the Review screen. Tag pairs (White, Black, Result) are read when present, move numbers,
comments in braces and variations in parentheses are skipped, and a move that is illegal or
unreadable stops the import and names the move it failed on instead of guessing. The
import adds nothing to the library.

**PGN share** — every card in the Library has a Share button: the PGN of that game,
with its White, Black and Result tags, goes to the system share sheet as text. A game
with no moves has nothing to share and says so instead of opening the sheet, and sharing
only reads the saved game — it never changes it.

**Sound** — a short tone when a piece moves, a lower one when it captures, a bright one
for check, a two-note phrase when the game ends, and in the puzzles a short rising phrase
when one is solved and a low tone on a wrong move. The tones are generated on the device
as 16 bit samples and played with AudioTrack on their own thread, so no audio file is
bundled and a sound never delays a move. The Sound switch in the Themes screen turns them
off and on, the puzzle tones included, and the choice is stored. Beside it, the Vibration
switch turns off the buzz a move and a capture give in the game and is stored on its own;
turning it on gives one short buzz so the player can feel it work.

**Achievements** — six local achievements reached from the home screen: a first win
against the computer, a win on Hard, a mate within ten of the player's own moves, a
seven-day puzzle streak, a hundred puzzles solved and an opening line learned. Earned
ones show the day they were earned, locked ones show their condition; everything is
stored and read on the device only.

**Endgame drills** — reached from the home screen: king and queen, king and rook or king
and pawn against the bare king. The player takes the winning side against the engine and
the drill counts as done when the mate or the promotion arrives within the move limit on
the card. Restart plays the same position again, All drills goes back to the list, and the
best result of every drill is kept on the device. A Hint pill asks the engine for the best
move of the drill position on a worker thread and draws it as the hint arrow on the board
without playing it; the moves, the move limit and the best result stay untouched. The
drill board follows the same stored 2D/3D choice as the other boards: the cube switch in
the drill view's top bar swaps it, with the position, the legal-move markers, the last
move and the hint arrow redrawn on the 3D board, and switching never resets the drill,
its move count, its move limit or its best result.

**Analysis board** — reached from the home screen: a free board where both sides can be
moved, with the evaluation bar and the engine's best move for the position sitting in
front of it, computed on a worker thread with a Cancel while it thinks. Undo steps back,
Flip turns the board, Reset returns to the position the analysis started from, a FEN on
the clipboard sets a new position, and the Copy FEN pill puts the FEN of the position on
the board on the clipboard with a short note saying it was copied — the position, the
moves and the marks stay as they were. The Mark button turns the board from moving pieces
to drawing the player's own notes: a tap cycles a square from a green plan to a red threat
and back to nothing, a drag from one square to another draws an arrow, and a second tap
on Mark goes back to moving. Clear wipes every mark. Marks never touch the position: a
move, an undo, a reset or a pasted FEN leaves them where they are, and they are drawn
on the board surface on the 2D and the 3D board alike. A saved game in the Library opens
on the analysis board with its moves already played: the player can go on from the game's
final position or Undo back through it, and the saved game is only read. Nothing played
on the analysis board is saved as a game.

**Quality** — the 3D board runs at one of three profiles, picked for the device from its
OpenGL ES version, cores, screen size and GPU name, and overridable in the Themes screen
(Auto, High, Balanced, Performance). High renders the scene 1.3× larger and scales it down
for anti-aliasing with soft shadows; Balanced renders at screen resolution with a simple
contact shadow; Performance renders at 72% of the screen with no shadows and no
anti-aliasing. The renderer only draws when something changed: a tap, a drag, a move in
flight. When the board leaves the screen it drops its programs and buffers and builds them
again on return, and when frames keep averaging over 22 ms it steps one profile down. The
game state, the clocks and the engine never read anything from the renderer.

**Motion** — a move on the 3D board lifts off its square, arcs over the board and settles
on the target; a captured piece keeps its square until the moving piece lands, then it
shrinks and fades away. A piece can also be dragged: it follows the finger lifted above
the board while the legal-move markers stay up, and drops on the square under the finger.
Promotion picks one of the four pieces and then plays the same arc. Only the moving
piece's place in the world changes per frame; the board itself is laid out once.

**Materials** — the board and the pieces can be made of polished wood, marble, matte
ceramic, obsidian or ivory. The patterns are procedural, written in the fragment shader
(grain, veins, speckle, glass, softness) over the tested surface position — no image
files, no textures to download. The board keeps its palette colours and takes the finish
of the chosen material; the pieces take its light and dark side. The Themes screen picks
both finishes and previews the combination on the 3D board, and the choice reaches the
2D board surface, the captured rows and the promotion picker at the same time.

**Assets** — interface icons from [Lucide](https://lucide.dev) (ISC) and the Cburnett
Staunton piece set (CC BY-SA 3.0), both shipped as vector drawables. See
[ATTRIBUTION.md](ATTRIBUTION.md).

## Project layout

```
app/src/main/java/com/gambit/chess/
  MainActivity.kt          home screen
  SetupActivity.kt         opponent, difficulty, colour, time control
  GameActivity.kt          game: board, clocks, engine, saving
  ReviewActivity.kt        evaluation bar, best moves, verdicts
  PuzzlesActivity.kt       daily puzzle and streak
  PastPuzzlesActivity.kt   the last thirty days of puzzles, with a tick on solved days
  OpeningsActivity.kt      opening trainer
  LibraryActivity.kt       saved games
  ThemesActivity.kt        board palettes and piece rendering
  AnalysisActivity.kt      free analysis board with the engine's evaluation
  EndgamesActivity.kt      endgame drills against the engine
  AchievementsActivity.kt  the achievements earned and locked on this device
  game/Chess.kt            board representation, move generation, SAN, FEN
  game/Engine.kt           search and evaluation
  game/Clock.kt            time controls and the two clocks
  game/Analysis.kt         review, verdicts, win percentage
  data/Archive.kt          saved-game record and its plain-text codec
  data/GameStore.kt        preferences, library, stats, progress
  data/Puzzles.kt          bundled puzzles, rules, streak, solved-day log and archive
  data/Openings.kt         bundled lines, SAN lookup, trainer
  data/Pgn.kt              PGN reading and sharing: tags, move tokens, replay from the start
  data/Endgames.kt         bundled endgame drills, the finish rule, best results
  data/Achievements.kt     the six achievements, their rules and the day they were earned
  audio/Tone.kt            the note and phrase shapes, as 16 bit samples
  audio/Sounds.kt          the four game tones, played with AudioTrack
  ui/Theme.kt              palette, board themes, dp helpers, text and shape builders
  ui/PieceArt.kt           piece rendering, rasterised once then scaled
  ui/BoardView.kt          board rendering, touch, drag, animation, promotion
  ui/Marks.kt              the player's square highlights and arrows, kept apart from the game
  ui/Widgets.kt            backdrop, avatar, captured pieces, icon and eval bar buttons
  ui/Components.kt         shared screen furniture: top bar, pills, chips, cards
  ui/Haptics.kt            the move and capture buzzes, behind the Vibration switch
  ui/BoardSurface.kt       what the game screen needs from a board, 2D or 3D
  gl/MeshBuilder.kt        lattices, sweeps, rings, discs: geometry built on the CPU
  gl/Pieces.kt             the six Staunton piece profiles and their meshes
  gl/BoardGeometry.kt      squares, bevelled frame and move markers
  gl/GlBoardView.kt        GLSurfaceView, shaders, camera, picking, 3D rendering
  gl/GlSupport.kt          OpenGL ES 2.0 detection for the 2D fallback
  gl/Motion.kt             the arc a moving piece follows, the lift of a drag
  gl/Quality.kt            the three profiles, the device pick and the frame budget
  ui/Materials.kt          the five finishes: colours, gloss and pattern strength
app/src/test/java/com/gambit/chess/
  ChessTest.kt             rules, engine, clocks, review, puzzles, openings, archive
```

## Tests

```bash
gradle testDebugUnitTest
```

The suite covers perft node counts for the start position and Kiwipete, castling
legality (including castling through check), en passant, promotion, checkmate,
stalemate, insufficient material, FEN round-trips, SAN disambiguation, make/unmake
integrity, engine move legality, clock charging, pause and flagging, review verdicts, the
archive codec, and every bundled puzzle and opening line.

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
