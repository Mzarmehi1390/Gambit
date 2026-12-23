package com.gambit.chess

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.data.GameStore
import com.gambit.chess.ui.IconButton
import com.gambit.chess.ui.Material
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.PieceArt
import com.gambit.chess.ui.card
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.iconView
import com.gambit.chess.ui.label
import com.gambit.chess.ui.pill
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.screenRoot
import com.gambit.chess.ui.scrollColumn
import com.gambit.chess.ui.sectionLabel
import com.gambit.chess.ui.title
import com.gambit.chess.data.localEpochDay

/**
 * The home screen: the way into every part of the app. New game, the daily puzzle, the
 * opening trainer, the saved-game library and the board themes each have their own page.
 */
class MainActivity : Activity() {

    private lateinit var store: GameStore
    private lateinit var statsRow: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)
        PieceArt.style = store.pieceStyle
        PieceArt.material = Material.byIndex(store.pieceMaterial)

        val (scroll, column) = scrollColumn(18f)
        column.setPadding(column.paddingLeft, dpi(14f), column.paddingRight, column.paddingBottom)

        column.addView(buildHeader())
        column.addView(buildHero(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(178f)))

        statsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        column.addView(statsRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(74f)).also { it.topMargin = dpi(12f) })

        column.addView(sectionLabel("TRAIN"))
        column.addView(buildGrid())

        column.addView(sectionLabel("ABOUT"))
        column.addView(buildFooter())

        setContentView(screenRoot(scroll))
    }

    override fun onResume() {
        super.onResume()
        PieceArt.style = store.pieceStyle
        PieceArt.material = Material.byIndex(store.pieceMaterial)
        refresh()
    }

    // ---------------------------------------------------------------- header

    private fun buildHeader(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpi(16f))
        }

        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(title("GAMBIT", 30f, Palette.text, 0.24f))
        titles.addView(label("CHESS · TRAIN · PLAY", 8.5f, Palette.accent, "sans-serif-medium", 0.34f))
        row.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val about = IconButton(this, R.drawable.ic_settings, Palette.text)
        about.contentDescription = "About, credits and licences"
        about.setOnClickListener { showAbout() }
        row.addView(about, LinearLayout.LayoutParams(dpi(40f), dpi(40f)))

        return row
    }

    private fun heroBackground(): GradientDrawable {
        val d = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#22303F"), Palette.card)
        )
        d.cornerRadius = dpi(26f).toFloat()
        d.setStroke(dpi(1f), Color.argb(70, 242, 178, 74))
        return d
    }

    private fun buildHero(): View {
        val hero = FrameLayout(this).apply {
            background = heroBackground()
            clipToOutline = true
            isClickable = true
            contentDescription = "New game"
            setOnClickListener { startActivity(Intent(this@MainActivity, SetupActivity::class.java)) }
        }

        val knight = ImageView(this).apply {
            setImageResource(R.drawable.piece_wn)
            rotation = -8f
            alpha = 0.96f
        }
        hero.addView(
            knight,
            FrameLayout.LayoutParams(dpi(116f), dpi(116f), Gravity.END or Gravity.CENTER_VERTICAL).also {
                it.rightMargin = dpi(2f)
            }
        )

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(20f), dpi(18f), dpi(20f), dpi(18f))
        }
        column.addView(label("PLAY", 9f, Palette.accent, "sans-serif-medium", 0.30f))
        column.addView(title("New game", 27f, Palette.text, 0.0f).apply {
            setPadding(0, dpi(4f), 0, dpi(2f))
        })
        column.addView(
            label("Two players or the engine · clocks or casual", 10.5f, Palette.textDim, "sans-serif", 0.01f)
                .apply { setLineSpacing(dpi(2f).toFloat(), 1f) }
        )

        val start = pill("Choose mode", true).apply {
            isClickable = false
            setPadding(dpi(18f), dpi(9f), dpi(18f), dpi(9f))
        }
        column.addView(start, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.topMargin = dpi(14f)
        })

        hero.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        return hero
    }

    // ---------------------------------------------------------------- stats

    private fun refresh() {
        val stats = store.stats()
        val streak = store.puzzleState().activeStreak(localEpochDay())
        statsRow.removeAllViews()
        statsRow.addView(
            statTile(Integer.toString(stats.games), "Games", Palette.text),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).also { it.rightMargin = dpi(6f) }
        )
        statsRow.addView(
            statTile(if (stats.rated == 0) "—" else "${stats.winRate}%", "Win rate", Palette.mint),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).also {
                it.rightMargin = dpi(6f)
                it.leftMargin = dpi(6f)
            }
        )
        statsRow.addView(
            statTile(Integer.toString(streak), "Streak", Palette.accent),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).also { it.leftMargin = dpi(6f) }
        )
    }

    private fun statTile(value: String, caption: String, tint: Int): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(14f), dpi(10f), dpi(14f), dpi(10f))
            background = rounded(Palette.card, 18f, Color.argb(22, 255, 255, 255), 1f)
        }
        c.addView(title(value, 21f, tint, 0.02f))
        c.addView(label(caption.uppercase(), 8.5f, Palette.textDim, "sans-serif-medium", 0.18f))
        return c
    }

    // ---------------------------------------------------------------- grid

    private fun buildGrid(): View {
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val streak = store.puzzleState().activeStreak(localEpochDay())
        val puzzleBadge = if (streak > 0) "STREAK $streak" else null

        grid.addView(
            gridRow(
                tile(
                    icon = R.drawable.ic_puzzle,
                    heading = "Daily puzzle",
                    line = "One tactic a day, streak counted",
                    tint = Palette.accent,
                    badge = puzzleBadge
                ) { startActivity(Intent(this, PuzzlesActivity::class.java)) },
                tile(
                    icon = R.drawable.ic_book,
                    heading = "Openings",
                    line = "Learn four real lines move by move",
                    tint = Palette.mint
                ) { startActivity(Intent(this, OpeningsActivity::class.java)) }
            )
        )
        grid.addView(
            gridRow(
                tile(
                    icon = R.drawable.ic_save,
                    heading = "Library",
                    line = "Replay, review or resume your games",
                    tint = Palette.mint
                ) { startActivity(Intent(this, LibraryActivity::class.java)) },
                tile(
                    icon = R.drawable.ic_palette,
                    heading = "Themes",
                    line = "Three boards, two piece styles",
                    tint = Palette.accent
                ) { startActivity(Intent(this, ThemesActivity::class.java)) }
            )
        )
        grid.addView(
            gridRow(
                tile(
                    icon = R.drawable.ic_crown,
                    heading = "Endgames",
                    line = "Queen, rook and pawn drills",
                    tint = Palette.mint
                ) { startActivity(Intent(this, EndgamesActivity::class.java)) },
                tile(
                    icon = R.drawable.ic_scale,
                    heading = "Analysis",
                    line = "Free board with the engine's best move",
                    tint = Palette.accent
                ) { startActivity(Intent(this, AnalysisActivity::class.java)) }
            )
        )
        grid.addView(
            gridRow(
                tile(
                    icon = R.drawable.ic_medal,
                    heading = "Achievements",
                    line = "What you have earned on this device",
                    tint = Palette.mint
                ) { startActivity(Intent(this, AchievementsActivity::class.java)) }
            )
        )
        return grid
    }

    private fun gridRow(a: View, b: View? = null): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpi(6f), 0, dpi(6f))
        }
        if (b == null) {
            row.addView(a, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(112f)))
        } else {
            row.addView(a, LinearLayout.LayoutParams(0, dpi(112f), 1f).also { it.rightMargin = dpi(6f) })
            row.addView(b, LinearLayout.LayoutParams(0, dpi(112f), 1f).also { it.leftMargin = dpi(6f) })
        }
        return row
    }

    private fun tile(
        icon: Int,
        heading: String,
        line: String,
        tint: Int,
        badge: String? = null,
        onClick: () -> Unit
    ): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(14f), dpi(16f), dpi(14f))
            background = rounded(Palette.card, 20f, Color.argb(22, 255, 255, 255), 1f)
            isClickable = true
            contentDescription = heading
            setOnClickListener { onClick() }
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(iconView(icon, tint, 24f))
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        if (badge != null) {
            val chip = label(badge, 8f, Palette.accent, "sans-serif-medium", 0.12f).apply {
                setPadding(dpi(8f), dpi(4f), dpi(8f), dpi(4f))
                background = rounded(Color.argb(28, 242, 178, 74), 8f, Color.argb(80, 242, 178, 74), 1f)
            }
            top.addView(chip)
        }
        c.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(26f)))

        val name = title(heading, 14f, Palette.text, 0.01f).apply { setPadding(0, dpi(12f), 0, 0) }
        c.addView(name)
        c.addView(
            label(line, 10f, Palette.textDim, "sans-serif", 0.01f).apply {
                setLineSpacing(dpi(2f).toFloat(), 1f)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
        )
        return c
    }

    // ---------------------------------------------------------------- footer / about

    private fun buildFooter(): View {
        val c = card(20f).apply { setPadding(dpi(18f), dpi(16f), dpi(18f), dpi(16f)) }
        c.addView(
            label(
                "Gambit 1.0 · works offline · no account, no ads, no tracking.\n" +
                    "All notation, rules and analysis run on the device.",
                10.5f,
                Palette.textDim,
                "sans-serif",
                0.01f
            ).apply { setLineSpacing(dpi(3f).toFloat(), 1f) }
        )
        return c
    }

    private fun showAbout() {
        val body = "A complete chess game: alpha-beta engine with quiescence search in three " +
            "strengths, full rules, clocks, game review with move classification, daily tactics, " +
            "an opening trainer and a local library.\n\n" +
            "Pieces — Cburnett Staunton set, CC BY-SA 3.0.\n" +
            "Icons — Lucide, ISC.\n" +
            "Both converted from their official SVG sources."

        AlertDialog.Builder(this)
            .setTitle("Gambit")
            .setMessage(body)
            .setPositiveButton("Close", null)
            .show()
    }
}
