package com.gambit.chess

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gambit.chess.audio.SoundEvent
import com.gambit.chess.audio.Sounds
import com.gambit.chess.data.GameStore
import com.gambit.chess.game.GameState
import com.gambit.chess.gl.GlBoardView
import com.gambit.chess.gl.GlSupport
import com.gambit.chess.gl.Quality
import com.gambit.chess.gl.QualityRules
import com.gambit.chess.ui.BoardTheme
import com.gambit.chess.ui.BoardThemes
import com.gambit.chess.ui.BoardView
import com.gambit.chess.ui.ChipRow
import com.gambit.chess.ui.Haptics
import com.gambit.chess.ui.Material
import com.gambit.chess.ui.Motion
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.PieceArt
import com.gambit.chess.ui.PieceStyles
import com.gambit.chess.ui.brassFill
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.hairline
import com.gambit.chess.ui.label
import com.gambit.chess.ui.panel
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.screenRoot
import com.gambit.chess.ui.sectionLabel
import com.gambit.chess.ui.title
import com.gambit.chess.ui.topBar

/**
 * Settings: the board palettes, the piece sets and the five finishes the board and the
 * pieces can be made of, the graphics quality, the sound, vibration and coordinates
 * switches and the about and licence notes. Every choice is previewed live, stored and
 * applied at once.
 */
class SettingsActivity : Activity() {

    private lateinit var store: GameStore

    private lateinit var previewHost: FrameLayout
    private var preview2d: BoardView? = null
    private var preview3d: GlBoardView? = null
    private var previewNote: TextView? = null
    private var previewQuality: String = ""

    private val boardDots = ArrayList<View>()
    private val pieceDots = ArrayList<View>()

    private companion object {
        val QUALITY_LABELS = listOf("Auto", "High", "Balanced", "Performance")
        val QUALITY_KEYS = listOf(QualityRules.AUTO) + Quality.ALL.map { it.key }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)
        PieceArt.style = store.pieceStyle
        PieceArt.material = Material.byIndex(store.pieceMaterial)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }
        val top = topBar("Settings") { finish() }
        column.addView(
            top,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.setMargins(dpi(14f), dpi(6f), dpi(14f), 0)
            }
        )
        previewHost = FrameLayout(this)
        previewHost.background = panel(20f, Palette.cardHi, Palette.card, Palette.line, 1f)
        previewHost.setPadding(dpi(6f), dpi(6f), dpi(6f), dpi(6f))
        column.addView(
            previewHost,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(188f)).also {
                it.setMargins(dpi(16f), dpi(6f), dpi(16f), dpi(8f))
            }
        )
        showPreview()

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(4f), dpi(16f), dpi(24f))
        }
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        content.addView(sectionLabel("BOARD"))
        for ((i, t) in BoardThemes.ALL.withIndex()) {
            content.addView(paletteRow(t), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(50f)))
            if (i < BoardThemes.ALL.lastIndex) {
                content.addView(hairline(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(1f)))
            }
        }
        content.addView(hairline(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(1f)))
        content.addView(finishBlock("Board finish", store.boardMaterial) { index ->
            store.boardMaterial = index
            applyStyle()
        })
        content.addView(hairline(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(1f)))
        content.addView(
            switchRow("Coordinates", store.coordinates) { index ->
                store.coordinates = index == 1
                applyStyle()
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(52f))
        )

        content.addView(sectionLabel("PIECES"))
        for (i in PieceStyles.names.indices) {
            content.addView(pieceRow(i), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(50f)))
            if (i < PieceStyles.names.lastIndex) {
                content.addView(hairline(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(1f)))
            }
        }
        content.addView(hairline(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(1f)))
        content.addView(finishBlock("Piece finish", store.pieceMaterial) { index ->
            store.pieceMaterial = index
            applyStyle()
        })

        content.addView(sectionLabel("GRAPHICS"))
        content.addView(
            label("Quality", 12.5f, Palette.text, "sans-serif-medium", 0.02f).apply {
                setPadding(0, dpi(4f), 0, dpi(8f))
            }
        )
        val qualityRow = ChipRow(this, QUALITY_LABELS) { index ->
            store.quality = QUALITY_KEYS[index]
            applyQuality()
        }
        qualityRow.textSize = 10.5f
        qualityRow.index = QUALITY_KEYS.indexOf(store.quality).coerceAtLeast(0)
        content.addView(qualityRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(38f)))
        previewNote = label(previewText(), 10f, Palette.textDim, "sans-serif", 0.01f).apply {
            setPadding(0, dpi(8f), 0, 0)
            setLineSpacing(dpi(2f).toFloat(), 1f)
        }
        content.addView(previewNote)

        content.addView(sectionLabel("SOUND & HAPTICS"))
        content.addView(
            switchRow("Sound", store.sound) { index ->
                store.sound = index == 1
                Sounds.enabled = store.sound
                if (store.sound) Sounds.play(SoundEvent.MOVE)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(52f))
        )
        content.addView(hairline(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(1f)))
        content.addView(
            switchRow("Vibration", store.haptics) { index ->
                store.haptics = index == 1
                Haptics.enabled = store.haptics
                if (store.haptics) Haptics.buzz(window.decorView)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(52f))
        )
        content.addView(
            label(
                "Move, capture, check, end and puzzle tones, made on the device. Vibration buzzes on a move, a capture, check and the end of a game.",
                10f,
                Palette.textDim,
                "sans-serif",
                0.01f
            ).apply {
                setPadding(0, dpi(8f), 0, 0)
                setLineSpacing(dpi(2f).toFloat(), 1f)
            }
        )

        content.addView(sectionLabel("ABOUT"))
        content.addView(
            label(
                "A complete chess game: alpha-beta engine with quiescence search in three " +
                    "strengths, full rules, clocks, game review with move classification, daily " +
                    "tactics, a 2D and a 3D board and a local library.\n\n" +
                    "Gambit 1.0 · works offline · no account, no ads, no tracking.\n\n" +
                    "Pieces — Cburnett Staunton set, CC BY-SA 3.0.\n" +
                    "3D knight — clarkerubber Staunton-Pieces, MIT.\n" +
                    "Icons — Lucide, ISC.\n" +
                    "Converted from their official sources.",
                10f,
                Palette.textDim,
                "sans-serif",
                0.01f
            ).apply {
                setLineSpacing(dpi(2.5f).toFloat(), 1f)
                setPadding(0, 0, 0, dpi(8f))
            }
        )

        val blocks = ArrayList<View>()
        blocks.add(top)
        for (i in 0 until content.childCount) blocks.add(content.getChildAt(i))

        setContentView(screenRoot(column))
        Motion.enter(this, 0L, 28L, 14f, *blocks.toTypedArray())
        paintSelection()
    }

    /** Builds the live preview and puts it in its host, replacing an older one. */
    private fun showPreview() {
        preview3d?.onPause()
        previewHost.removeAllViews()
        preview2d = null
        preview3d = null
        previewQuality = store.quality
        previewHost.addView(
            buildPreview(),
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        previewNote?.text = previewText()
    }

    /** The sentence under the quality row: what the chosen profile does on this device. */
    private fun previewText(): String {
        val resolved = GlSupport.quality(this, store.quality)
        return if (store.quality == QualityRules.AUTO) {
            "Auto picks ${resolved.title} on this device — ${resolved.note.lowercase()}."
        } else {
            "${resolved.title} — ${resolved.note.lowercase()}."
        }
    }

    private fun applyQuality() {
        previewNote?.text = previewText()
        if (previewQuality != store.quality) showPreview()
    }

    /** The live preview: the 3D board where the device can draw it, the 2D board otherwise. */
    private fun buildPreview(): View {
        if (!GlSupport.available(this)) {
            val view = BoardView(this).apply {
                theme = BoardThemes.byIndex(store.boardTheme)
                boardMaterial = Material.byIndex(store.boardMaterial)
                showCoordinates = store.coordinates
                interactive = false
                state = GameState()
            }
            preview2d = view
            return view
        }
        val view = GlBoardView(
            this,
            GlSupport.quality(this, store.quality),
            store.quality == QualityRules.AUTO
        ).apply {
            theme = BoardThemes.byIndex(store.boardTheme)
            boardMaterial = Material.byIndex(store.boardMaterial)
            pieceMaterial = Material.byIndex(store.pieceMaterial)
            interactive = false
            state = GameState()
        }
        preview3d = view
        return view
    }

    private fun finishBlock(caption: String, current: Int, onPick: (Int) -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpi(10f), 0, dpi(8f))
        }
        box.addView(label(caption, 12.5f, Palette.text, "sans-serif-medium", 0.02f))
        val row = ChipRow(this, Material.ALL.map { it.title }) { index -> onPick(index) }
        row.textSize = 10.5f
        row.index = current.coerceIn(0, Material.ALL.size - 1)
        box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(38f)).also {
            it.topMargin = dpi(8f)
        })
        return box
    }

    private fun switchRow(caption: String, on: Boolean, onPick: (Int) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            label(caption, 13f, Palette.text, "sans-serif-medium", 0.02f),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val chips = ChipRow(this, listOf("Off", "On")) { index -> onPick(index) }
        chips.textSize = 11f
        chips.index = if (on) 1 else 0
        row.addView(chips, LinearLayout.LayoutParams(dpi(116f), dpi(36f)))
        return row
    }

    /** Hands the stored choice to the preview and to the 2D piece drawing. */
    private fun applyStyle() {
        val palette = BoardThemes.byIndex(store.boardTheme)
        val boardFinish = Material.byIndex(store.boardMaterial)
        val pieceFinish = Material.byIndex(store.pieceMaterial)

        PieceArt.style = store.pieceStyle
        PieceArt.material = pieceFinish

        preview2d?.theme = palette
        preview2d?.boardMaterial = boardFinish
        preview2d?.showCoordinates = store.coordinates
        preview2d?.invalidate()

        preview3d?.theme = palette
        preview3d?.boardMaterial = boardFinish
        preview3d?.pieceMaterial = pieceFinish
    }

    override fun onPause() {
        preview3d?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        preview3d?.onResume()
    }

    private fun paletteRow(theme: BoardTheme): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            contentDescription = theme.name
            setOnClickListener {
                store.boardTheme = theme.index
                applyStyle()
                paintSelection()
                Motion.pulse(this)
            }
        }
        Motion.press(row)

        val swatch = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        swatch.addView(
            View(this).apply { background = rounded(theme.light, 7f, Palette.line, 1f) },
            LinearLayout.LayoutParams(dpi(22f), dpi(22f))
        )
        swatch.addView(
            View(this).apply { background = rounded(theme.dark, 7f, Palette.line, 1f) },
            LinearLayout.LayoutParams(dpi(22f), dpi(22f)).also { it.leftMargin = dpi(3f) }
        )
        row.addView(swatch, LinearLayout.LayoutParams(dpi(50f), dpi(30f)))
        row.addView(
            title(theme.name, 14f, Palette.text, 0.02f),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also { it.leftMargin = dpi(12f) }
        )
        val dot = View(this)
        row.addView(dot, LinearLayout.LayoutParams(dpi(18f), dpi(18f)))
        boardDots.add(dot)
        return row
    }

    private fun pieceRow(style: Int): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            contentDescription = PieceStyles.names[style]
            setOnClickListener {
                store.pieceStyle = style
                applyStyle()
                paintSelection()
                Motion.pulse(this)
            }
        }
        Motion.press(row)
        row.addView(
            title(PieceStyles.names[style], 14f, Palette.text, 0.02f),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val dot = View(this)
        row.addView(dot, LinearLayout.LayoutParams(dpi(18f), dpi(18f)))
        pieceDots.add(dot)
        return row
    }

    private fun paintSelection() {
        val board = store.boardTheme
        for (i in boardDots.indices) {
            val selected = BoardThemes.ALL[i].index == board
            boardDots[i].background = dotBackground(selected)
        }
        val style = store.pieceStyle
        for (i in pieceDots.indices) {
            val selected = i == style
            pieceDots[i].background = dotBackground(selected)
        }
    }

    private fun dotBackground(selected: Boolean) = if (selected) {
        brassFill(9f, stroke = Color.argb(170, 255, 240, 200), strokeDp = 2f)
    } else {
        rounded(Color.argb(0, 0, 0, 0), 9f, Color.argb(160, 107, 77, 53), 1.5f)
    }
}
