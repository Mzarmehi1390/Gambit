package com.gambit.chess

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gambit.chess.data.GameStore
import com.gambit.chess.game.GameState
import com.gambit.chess.ui.BoardTheme
import com.gambit.chess.ui.BoardThemes
import com.gambit.chess.ui.BoardView
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.PieceArt
import com.gambit.chess.ui.PieceStyles
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.label
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.screenRoot
import com.gambit.chess.ui.sectionLabel
import com.gambit.chess.ui.title
import com.gambit.chess.ui.topBar

/**
 * Themes: three board palettes and two piece renderings. The choice is stored and
 * repaints the preview — and every board in the app — immediately.
 */
class ThemesActivity : Activity() {

    private lateinit var store: GameStore
    private lateinit var preview: BoardView
    private val boardRows = ArrayList<View>()
    private val pieceRows = ArrayList<View>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)
        PieceArt.style = store.pieceStyle

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(12f))
        }
        column.addView(topBar("Themes") { finish() })

        preview = BoardView(this).apply {
            theme = BoardThemes.byIndex(store.boardTheme)
            interactive = false
            state = GameState()
        }
        column.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(200f)))

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpi(8f), 0, dpi(20f))
        }
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        content.addView(sectionLabel("BOARD"))
        for (t in BoardThemes.ALL) {
            val row = boardRow(t)
            boardRows.add(row)
            content.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(64f)).also {
                it.topMargin = dpi(5f)
                it.bottomMargin = dpi(5f)
            })
        }

        content.addView(sectionLabel("PIECES"))
        for (i in PieceStyles.names.indices) {
            val row = pieceRow(i)
            pieceRows.add(row)
            content.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(64f)).also {
                it.topMargin = dpi(5f)
                it.bottomMargin = dpi(5f)
            })
        }

        setContentView(screenRoot(column))
        paintSelection()
    }

    private fun boardRow(theme: BoardTheme): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(10f))
            isClickable = true
            setOnClickListener {
                store.boardTheme = theme.index
                preview.theme = theme
                preview.invalidate()
                paintSelection()
            }
        }

        val swatch = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        swatch.addView(View(this).apply { background = rounded(theme.light, 8f) }, LinearLayout.LayoutParams(dpi(26f), dpi(26f)))
        swatch.addView(View(this).apply { background = rounded(theme.dark, 8f) }, LinearLayout.LayoutParams(dpi(26f), dpi(26f)).also { it.leftMargin = dpi(3f) })
        row.addView(swatch, LinearLayout.LayoutParams(dpi(58f), dpi(32f)))

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(title(theme.name, 13.5f, Palette.text, 0.01f))
        texts.addView(label(theme.note, 10f, Palette.textDim, "sans-serif", 0.01f))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also { it.leftMargin = dpi(12f) })

        return row
    }

    private fun pieceRow(style: Int): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(10f))
            isClickable = true
            setOnClickListener {
                store.pieceStyle = style
                PieceArt.style = style
                preview.invalidate()
                paintSelection()
            }
        }

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(title(PieceStyles.names[style], 13.5f, Palette.text, 0.01f))
        texts.addView(label(PieceStyles.notes[style], 10f, Palette.textDim, "sans-serif", 0.01f))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun paintSelection() {
        val board = store.boardTheme
        for (i in boardRows.indices) {
            val selected = BoardThemes.ALL[i].index == board
            boardRows[i].background = rounded(
                if (selected) Palette.cardHi else Palette.card,
                18f,
                if (selected) Palette.accent else Color.argb(20, 255, 255, 255),
                1f
            )
        }
        val style = store.pieceStyle
        for (i in pieceRows.indices) {
            val selected = i == style
            pieceRows[i].background = rounded(
                if (selected) Palette.cardHi else Palette.card,
                18f,
                if (selected) Palette.accent else Color.argb(20, 255, 255, 255),
                1f
            )
        }
    }
}
