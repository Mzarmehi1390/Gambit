# Gambit — Chess

A complete Android chess game: a home screen, a mode screen, and the game itself — play a
friend on one device, or take on the engine at Easy, Medium or Hard, with real clocks.
Plus a daily puzzle, a game review, a local library and settings for the board, pieces,
sound and graphics.

## The screens

| Screen | What it does |
|---|---|
| **Home** | One bold start screen: the 3D board with a giant knight turning behind the title, a large Play button, quiet entries for Puzzles and Library, and Settings in the corner |
| **New game** | Opponent (two players or computer), difficulty, colour, time control and board |
| **Game** | The board edge to edge (2D or 3D) between two slim floating player plates with captured pieces and a compact clock, one bottom dock for pause, undo, hint, flip and resign, a thin move line, and the result card |
| **Review** | Evaluation bar, engine's best move, verdict for every move, accuracy per side — on the 2D or the 3D board |
| **Puzzles** | One daily tactic, streak counter, hint, solution — on the 2D or the 3D board |
| **Library** | Every finished or unfinished game, replay in review or resume; import a PGN from the clipboard, share a saved game as PGN |
| **Settings** | Three board palettes, two piece renderings and five finishes, quality, coordinates, sound and vibration switches, live preview, about and licences |

## What's inside

**Rules** — full legal move generation: castling, en passant, promotion, check,
checkmate, stalemate, the fifty-move rule, threefold repetition and insufficient
material. Moves are written in standard algebraic notation (SAN), and imported PGN is
replayed through the same rules.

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
the engine is not thinking. An unfinished game keeps both clocks when it is left and
resumed from the Library: the remaining time of each side is saved with the game, shown on
the library row, and the clock continues from exactly where it stopped with its increments
unchanged; older saved games without times start from the time control's full base.

**Review** — the same engine scores every position of a finished game. Each move is
compared with the best move found on the same scale and classified as best, good,
inaccuracy, mistake or blunder; the screen shows an evaluation bar, the best move and the
accuracy per side. Analysis runs on a worker thread with a cancel button.

**Puzzles** — a bundled set of mate-in-one, mate-in-two and material-win positions, one
per local day. A hint after the first miss, the solution after the second; the streak
counts consecutive days and resets when a day is missed. Another loads a practice position
from the set.

**Interface** — tap or drag pieces, legal-move dots, last-move and check highlights,
animated moves, in-board promotion picker, hint arrow, undo, board flip, captured pieces
with material count and a result card. The 2D board is drawn as crafted furniture: pieces
carry soft gradient shading, crisp outlines and a real drop shadow on their squares and
while dragged; the board has a bevelled frame, an inner shadow and finer wood, marble and
obsidian grain; the selected square, legal moves and the last move glow and breathe as
rings instead of flat colour blocks, and the captured rows and the promotion picker follow
the same piece art. The result card's Swap sides button starts a rematch with the same
opponent, difficulty and time control but the other colour — the board flipped in a
two-player game. A Coordinates switch in the Settings screen hides or shows the file and
rank letters along the edge of the 2D board; the choice is stored on the device and the
board repaints as soon as the switch changes.

**3D board** — the cube button in the game header swaps the board for an OpenGL ES
rendering of the same position: a lit board with a bevelled frame and volumetric Staunton
pieces (five surfaces of revolution, the knight swept along a curved spine). The studio
lighting sets a warm key light from the upper right, a cool fill from the left and a cool
rim that outlines every piece; a soft contact shadow sits under each piece and the floor
under the board carries a faint reflection of the board and its frame. The meshes are cut
finer: the king and queen have deeper crowns with a cross on the king, the knight has a
cleaner neck and head, and the rooks and bishops carry turned collars. Selection,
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
bundled and a sound never delays a move. The Sound switch in the Settings screen turns them
off and on, the puzzle tones included, and the choice is stored. Beside it, the Vibration
switch turns off the buzz a move and a capture give in the game and is stored on its own;
turning it on gives one short buzz so the player can feel it work.

**Quality** — the 3D board runs at one of three profiles, picked for the device from its
OpenGL ES version, cores, screen size and GPU name, and overridable in the Settings screen
(Auto, High, Balanced, Performance). High renders the scene 1.3× larger and scales it down
for anti-aliasing with two-layer soft shadows; Balanced renders at screen resolution with a
simple contact shadow; Performance renders at 72% of the screen with no shadows and no
anti-aliasing. The studio floor and the reflection of the board are drawn on the profiles
with shadows, so the lowest one stays the lightest. The renderer only draws when something
changed: a tap, a drag, a move in flight. When the board leaves the screen it drops its
programs and buffers and builds them again on return, and when frames keep averaging over
22 ms it steps one profile down. The game state, the clocks and the engine never read
anything from the renderer.

**Motion** — a move on the 3D board lifts off its square, leans into the arc and lands with
a tiny settle and a soft shadow that widens and lightens as it rises; a captured piece keeps
its square until the moving piece lands, then topples over its edge and falls away; the
selected piece rises a touch above its square; the check square breathes with a slow coral
pulse; the idle camera drifts gently when nothing is happening; and switching between the 2D
and the 3D board cross-fades instead of snapping. A piece can also be dragged: it follows the
finger lifted above the board while the legal-move markers stay up, and drops on the square
under the finger. Promotion picks one of the four pieces and then plays the same arc. Only the
moving piece's place in the world changes per frame; the board itself is laid out once.

**Materials** — the board and the pieces can be made of polished wood, marble, matte
ceramic, obsidian or ivory. The patterns are procedural, written in the fragment shader
(grain, veins, speckle, glass, softness) over the tested surface position — no image
files, no textures to download. The board keeps its palette colours and takes the finish
of the chosen material; the pieces take its light and dark side. The Settings screen picks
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
  LibraryActivity.kt       saved games
  SettingsActivity.kt      board palettes, pieces, quality and switches
  game/Chess.kt            board representation, move generation, SAN, FEN
  game/Engine.kt           search and evaluation
  game/Clock.kt            time controls and the two clocks
  game/Analysis.kt         review, verdicts, win percentage
  data/Archive.kt          saved-game record and its plain-text codec
  data/GameStore.kt        preferences, library, stats, puzzle streak
  data/Puzzles.kt          bundled puzzles, rules and streak
  data/Pgn.kt              PGN reading, SAN lookup and sharing
  audio/Tone.kt            the note and phrase shapes, as 16 bit samples
  audio/Sounds.kt          the game and puzzle tones, played with AudioTrack
  ui/Theme.kt              palette, board themes, dp helpers, text and shape builders
  ui/Motion.kt             the shared motion language: entrances, spring presses, pulses
  ui/PieceArt.kt           piece rendering, rasterised once then scaled
  ui/BoardView.kt          board rendering, touch, drag, animation, promotion
  ui/Widgets.kt            backdrop, avatar, captured pieces, icon and eval bar buttons
  ui/Components.kt         shared screen furniture: top bar, pills, chips, cards
  ui/Haptics.kt            the move, capture, check and game-end buzzes, behind the Vibration switch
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
  ChessTest.kt             rules, engine, clocks, review, puzzles, PGN, archive, sound
```

## Tests

```bash
gradle testDebugUnitTest
```

The suite covers perft node counts for the start position and Kiwipete, castling
legality (including castling through check), en passant, promotion, checkmate,
stalemate, insufficient material, FEN round-trips, SAN disambiguation, make/unmake
integrity, engine move legality, clock charging, pause and flagging, review verdicts, PGN
reading and sharing, the archive codec, every bundled puzzle, the sound shapes and the
haptics.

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
