package com.gambit.chess

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gambit.chess.data.ArchivedGame
import com.gambit.chess.data.GameStore
import com.gambit.chess.data.Pgn
import com.gambit.chess.data.PgnRead
import com.gambit.chess.data.PgnShare
import com.gambit.chess.game.formatClockMs
import com.gambit.chess.ui.Motion
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.label
import com.gambit.chess.ui.pill
import com.gambit.chess.ui.prepareWindow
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
    private var entered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(12f))
        }
        val top = topBar("Library") { finish() }
        column.addView(top)

        val importRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpi(4f), 0, dpi(10f))
        }
        val importButton = pill("Import PGN from clipboard", false)
        importButton.contentDescription = "Import a game from the PGN on the clipboard"
        importButton.setOnClickListener { importFromClipboard() }
        importRow.addView(importButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(44f)))
        column.addView(importRow)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dpi(24f))
        }
        scroll.addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(screenRoot(column))
        Motion.enter(this, 20L, 60L, 14f, top, importRow)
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
                val replay = Pgn.replay(game.moves)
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
                startActivity(ReviewActivity.intent(this, replay.moves.toIntArray()))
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
        val games = store.library()

        if (games.isEmpty()) {
            list.addView(
                label(
                    "No saved games yet.\nEvery game you finish, and every game you leave half played, is kept here on the device.",
                    11f,
                    Palette.textDim,
                    "sans-serif",
                    0.01f
                ).apply {
                    setLineSpacing(dpi(3f).toFloat(), 1f)
                    setPadding(0, dpi(24f), 0, 0)
                }
            )
            animateListIfFirstTime()
            return
        }

        for (g in games) {
            list.addView(card(g), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.topMargin = dpi(6f)
                it.bottomMargin = dpi(6f)
            })
        }
        animateListIfFirstTime()
    }

    /** The rows cascade in the first time the screen opens; later refreshes stay still. */
    private fun animateListIfFirstTime() {
        if (entered) return
        entered = true
        val views = ArrayList<View>()
        for (i in 0 until list.childCount) views.add(list.getChildAt(i))
        if (views.isNotEmpty()) Motion.enter(this, 80L, 45L, 14f, *views.toTypedArray())
    }

    private fun card(g: ArchivedGame): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(18f), dpi(14f), dpi(18f), dpi(14f))
            background = rounded(Palette.card, 20f, if (g.resumable) Color.argb(70, 242, 178, 74) else Color.argb(22, 255, 255, 255), 1f)
            isClickable = true
            contentDescription = "Open ${g.title} in review"
            setOnClickListener { startActivity(ReviewActivity.intent(this@LibraryActivity, g.moves)) }
        }
        Motion.press(c)

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(title(g.title, 15f, Palette.text, 0.01f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(
            label(
                if (g.resumable) "IN PROGRESS" else g.result,
                9f,
                if (g.resumable) Palette.accent else Palette.mint,
                "sans-serif-medium",
                0.14f
            )
        )
        c.addView(top)

        val moves = g.moves.size
        val meta = StringBuilder()
        meta.append(if (g.isAi) "vs ${g.difficulty} engine" else "Two players")
        meta.append(" · ").append(moves).append(if (moves == 1) " move" else " moves")
        if (!g.resumable) meta.append(" · ").append(g.detail)
        c.addView(
            label(meta.toString(), 10f, Palette.textDim, "sans-serif", 0.01f).apply {
                setPadding(0, dpi(6f), 0, 0)
            }
        )
        if (g.resumable && g.whiteMs >= 0L && g.blackMs >= 0L) {
            c.addView(
                label(
                    "Clock  White ${formatClockMs(g.whiteMs)} · Black ${formatClockMs(g.blackMs)}",
                    10f,
                    Palette.accent,
                    "sans-serif-medium",
                    0.02f
                ).apply {
                    setPadding(0, dpi(4f), 0, 0)
                }
            )
        }
        c.addView(
            label(dateText(g.savedAt), 9.5f, Palette.textDim, "sans-serif-medium", 0.10f).apply {
                setPadding(0, dpi(4f), 0, 0)
            }
        )

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpi(12f), 0, 0)
        }
        val review = pill("Review", false)
        review.setOnClickListener {
            startActivity(ReviewActivity.intent(this, g.moves))
        }
        buttons.addView(review, LinearLayout.LayoutParams(0, dpi(40f), 1f).also { it.rightMargin = dpi(6f) })

        if (g.resumable) {
            val resume = pill("Resume", true)
            resume.setOnClickListener {
                val intent = Intent(this, GameActivity::class.java).apply {
                    putExtra(GameActivity.EXTRA_RESUME_ID, g.id)
                }
                startActivity(intent)
            }
            buttons.addView(resume, LinearLayout.LayoutParams(0, dpi(40f), 1f).also { it.rightMargin = dpi(6f) })
        }

        val share = pill("Share", false)
        share.contentDescription = "Share the PGN of ${g.title}"
        share.setOnClickListener { shareGame(g) }
        buttons.addView(share, LinearLayout.LayoutParams(0, dpi(40f), 1f).also { it.rightMargin = dpi(6f) })

        val delete = pill("Delete", false)
        delete.setOnClickListener { confirmDelete(g) }
        buttons.addView(delete, LinearLayout.LayoutParams(0, dpi(40f), 0.8f))
        c.addView(buttons)

        return c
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
