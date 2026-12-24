package com.gambit.chess

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import com.gambit.chess.data.ArchivedGame
import com.gambit.chess.data.GameStore
import com.gambit.chess.data.Pgn
import com.gambit.chess.data.PgnRead
import com.gambit.chess.data.PgnShare
import com.gambit.chess.game.GameState
import com.gambit.chess.game.TimeControl
import com.gambit.chess.game.formatClockMs
import com.gambit.chess.ui.IconButton
import com.gambit.chess.ui.Motion
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.emptyState
import com.gambit.chess.ui.hairline
import com.gambit.chess.ui.label
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.quietPill
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.screenRoot
import com.gambit.chess.ui.title
import com.gambit.chess.ui.topBar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The local library: every game that was finished or left unfinished, newest first. */
class LibraryActivity : Activity() {

    private lateinit var store: GameStore
    private lateinit var list: LinearLayout
    private lateinit var countText: TextView
    private var entered = false
    private val entryRows = ArrayList<View>()
    private val entryMarks = ArrayList<View>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }
        val top = topBar("Library") { finish() }
        column.addView(
            top,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.setMargins(dpi(14f), dpi(6f), dpi(14f), 0)
            }
        )

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(18f), dpi(4f), dpi(12f), dpi(6f))
        }
        countText = label("", 9.5f, Palette.textDim, "sans-serif-medium", 0.18f)
        header.addView(countText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val importButton = quietPill("IMPORT PGN", Palette.accent).apply {
            contentDescription = "Import a game from the PGN on the clipboard"
            minimumHeight = dpi(40f)
            setPadding(dpi(10f), dpi(10f), dpi(10f), dpi(10f))
            setOnClickListener { importFromClipboard() }
        }
        header.addView(importButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpi(40f)))
        column.addView(header)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), 0, dpi(16f), dpi(28f))
        }
        scroll.addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(screenRoot(column))
        Motion.enter(this, 20L, 60L, 14f, top, header)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    /**
     * Reads a PGN text from the clipboard, replays its moves from the start position and
     * opens the game in the review screen. Nothing is added to the library on the way: the
     * import only hands the moves to the review.
     */
    private fun importFromClipboard() {
        val manager = getSystemService(CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val text = manager?.primaryClip?.let { clip ->
            if (clip.itemCount == 0) "" else clip.getItemAt(0).coerceToText(this).toString()
        } ?: ""

        if (text.isBlank()) {
            message("Import PGN", "The clipboard is empty. Copy a PGN text first, then tap Import again.")
            return
        }

        when (val read = Pgn.read(text)) {
            is PgnRead.Failed -> message("Import PGN", read.why)
            is PgnRead.Ok -> {
                val game = read.game
                val startFen = game.startFen.trim()
                if (startFen.isNotEmpty()) {
                    val probe = GameState()
                    if (!probe.setFen(startFen)) {
                        message(
                            "Import stopped",
                            "The FEN tag in the PGN is not a valid position, so the import stops before the moves."
                        )
                        return
                    }
                }
                val replay = Pgn.replay(game.moves, startFen)
                val failed = replay.failed
                if (failed != null) {
                    message(
                        "Import stopped",
                        "The move $failed is not legal in the position before it, so the import stops there. " +
                            "${replay.moves.size} of ${game.moves.size} moves were played."
                    )
                    return
                }
                if (replay.moves.isEmpty()) {
                    message("Import PGN", "There are no moves to review.")
                    return
                }
                val who = if (game.white.isNotEmpty() && game.black.isNotEmpty()) {
                    "${game.white} – ${game.black}"
                } else {
                    ""
                }
                val summary = listOf(who, game.result).filter { it.isNotEmpty() }.joinToString(" · ")
                if (summary.isNotEmpty()) toast("Imported: $summary")
                startActivity(ReviewActivity.intent(this, replay.moves.toIntArray(), startFen))
            }
        }
    }

    private fun message(heading: String, text: String) {
        AlertDialog.Builder(this)
            .setTitle(heading)
            .setMessage(text)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun toast(text: String) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun refresh() {
        list.removeAllViews()
        entryRows.clear()
        entryMarks.clear()
        val games = store.library()
        countText.text = when {
            games.isEmpty() -> "NO GAMES"
            games.size == 1 -> "1 GAME"
            else -> "${games.size} GAMES"
        }

        if (games.isEmpty()) {
            val empty = emptyState(
                R.drawable.ic_library,
                "No saved games yet",
                "Every game you finish, and every game you leave half played, is kept here on the device."
            )
            entryRows.add(empty)
            list.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            animateListIfFirstTime()
            return
        }

        for ((i, g) in games.withIndex()) {
            val mark = resultMark(g)
            val row = gameRow(g, mark)
            list.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            entryRows.add(row)
            entryMarks.add(mark)
            if (i < games.lastIndex) {
                list.addView(hairline(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(1f)))
            }
        }
        animateListIfFirstTime()
    }

    /** The rows and their result marks cascade in the first time the screen opens. */
    private fun animateListIfFirstTime() {
        if (entered) return
        entered = true
        if (entryRows.isEmpty()) return
        Motion.enter(this, 70L, 45L, 14f, *entryRows.toTypedArray())
        for ((i, mark) in entryMarks.withIndex()) {
            Motion.pop(mark, (130L + i * 45L).coerceAtMost(420L))
        }
    }

    /** The animated result mark: a small tinted badge that says how the game ended. */
    private fun resultMark(g: ArchivedGame): TextView {
        val color = when {
            g.resumable -> Palette.accent
            g.result == "1-0" || g.result == "0-1" -> Palette.mint
            else -> Palette.textDim
        }
        val symbol = when {
            g.resumable -> "···"
            g.result == "1-0" -> "1–0"
            g.result == "0-1" -> "0–1"
            g.result == "1/2-1/2" -> "½–½"
            else -> "·"
        }
        val r = Color.red(color)
        val gr = Color.green(color)
        val b = Color.blue(color)
        return label(symbol, if (g.resumable) 15f else 12.5f, color, "sans-serif-black", 0.02f).apply {
            gravity = Gravity.CENTER
            background = rounded(
                Color.argb(30, r, gr, b),
                15f,
                Color.argb(120, r, gr, b),
                1f
            )
        }
    }

    private fun gameRow(g: ArchivedGame, mark: TextView): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(2f), dpi(14f), dpi(2f), dpi(14f))
            isClickable = true
            isFocusable = true
            contentDescription = "Open ${g.title} in review"
            setOnClickListener { startActivity(ReviewActivity.intent(this@LibraryActivity, g.moves, g.startFen)) }
        }
        Motion.press(row)
        row.addView(mark, LinearLayout.LayoutParams(dpi(46f), dpi(46f)))

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(
            title(g.title, 15.5f, Palette.text, 0.02f).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        val moves = g.moves.size
        val meta = StringBuilder()
        meta.append(if (g.isAi) "vs ${g.difficulty} engine" else "Two players")
        meta.append(" · ").append(moves).append(if (moves == 1) " move" else " moves")
        if (!g.resumable) meta.append(" · ").append(g.detail)
        texts.addView(
            label(meta.toString(), 10.5f, Palette.textDim, "sans-serif", 0.01f).apply {
                setPadding(0, dpi(4f), 0, 0)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        val timeControl = TimeControl.byKey(g.timeControl)
        if (g.resumable && g.whiteMs >= 0L && g.blackMs >= 0L) {
            texts.addView(
                label(
                    "Clock ${timeControl.label} ${timeControl.blurb}  ·  White ${formatClockMs(g.whiteMs)} · Black ${formatClockMs(g.blackMs)}",
                    10.5f,
                    Palette.accent,
                    "sans-serif-medium",
                    0.02f
                ).apply {
                    setPadding(0, dpi(4f), 0, 0)
                }
            )
        } else if (timeControl.timed) {
            texts.addView(
                label(
                    "Clock ${timeControl.label} ${timeControl.blurb}",
                    10.5f,
                    Palette.textDim,
                    "sans-serif-medium",
                    0.02f
                ).apply {
                    setPadding(0, dpi(4f), 0, 0)
                }
            )
        }
        texts.addView(
            label(dateText(g.savedAt), 9.5f, Palette.textDim, "sans-serif-medium", 0.10f).apply {
                setPadding(0, dpi(5f), 0, 0)
            }
        )
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
            it.leftMargin = dpi(14f)
            it.rightMargin = dpi(6f)
        })

        val menuButton = IconButton(this, R.drawable.ic_more, Palette.textDim).apply {
            contentDescription = "Actions for ${g.title}"
            setOnClickListener { showMenu(this, g) }
        }
        row.addView(menuButton, LinearLayout.LayoutParams(dpi(40f), dpi(40f)))
        return row
    }

    /** One clean menu with every action of a game: review, resume, share or delete. */
    private fun showMenu(anchor: View, g: ArchivedGame) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add("Review")
        if (g.resumable) menu.menu.add("Resume")
        menu.menu.add("Share PGN")
        menu.menu.add("Delete")
        menu.setOnMenuItemClickListener { item ->
            when (item.title.toString()) {
                "Review" -> {
                    startActivity(ReviewActivity.intent(this, g.moves, g.startFen))
                    true
                }
                "Resume" -> {
                    val intent = Intent(this, GameActivity::class.java).apply {
                        putExtra(GameActivity.EXTRA_RESUME_ID, g.id)
                    }
                    startActivity(intent)
                    true
                }
                "Share PGN" -> {
                    shareGame(g)
                    true
                }
                "Delete" -> {
                    confirmDelete(g)
                    true
                }
                else -> false
            }
        }
        menu.show()
    }

    /**
     * Hands the PGN of the game to the system share sheet as text. A game with no moves
     * has nothing to share, so it says so instead of opening the sheet; the saved game
     * is only read.
     */
    private fun shareGame(g: ArchivedGame) {
        val pgn = PgnShare.text(g)
        if (pgn == null) {
            message("Share PGN", "This game has no moves yet, so there is no PGN to share.")
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, pgn)
        }
        startActivity(Intent.createChooser(send, "Share PGN"))
    }

    private fun dateText(time: Long): String =
        SimpleDateFormat("d MMM yyyy · HH:mm", Locale.US).format(Date(time))

    private fun confirmDelete(g: ArchivedGame) {
        AlertDialog.Builder(this)
            .setTitle("Delete this game?")
            .setMessage("It is removed from the library on this device. This cannot be undone.")
            .setNegativeButton("Keep", null)
            .setPositiveButton("Delete") { _, _ ->
                store.delete(g.id)
                refresh()
            }
            .show()
    }
}
