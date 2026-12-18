package com.finis.chessmod

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : Activity() {

    companion object {
        private const val GAME_PACKAGE =
            "com.jacobstinson.chess"

        private const val TITLE = "мага Читы уцы"

        private const val INITIAL_FEN =
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
    }

    private val prefs by lazy {
        getSharedPreferences(
            "chess_mod_settings",
            Context.MODE_PRIVATE
        )
    }

    private val backgroundColor = Color.rgb(12, 14, 20)
    private val panelColor = Color.rgb(26, 29, 40)
    private val controlColor = Color.rgb(42, 46, 61)
    private val accentColor = Color.rgb(65, 237, 166)
    private val secondaryColor = Color.rgb(162, 171, 190)

    private lateinit var root: FrameLayout
    private lateinit var board: ChessBoardView
    private lateinit var bubble: TextView
    private lateinit var status: TextView

    private var panel: LinearLayout? = null

    private var previewEnabled = false
    private var selectedTab = 0

    private var fen = INITIAL_FEN
    private var uci = "e2e4"

    private fun dp(value: Int): Int {
        return (
            value * resources.displayMetrics.density
        ).roundToInt()
    }

    private fun rounded(
        color: Int,
        radius: Int = 16
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun text(
        value: String,
        size: Float = 15f,
        color: Int = Color.WHITE,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)

            if (bold) {
                setTypeface(
                    Typeface.DEFAULT,
                    Typeface.BOLD
                )
            }
        }
    }

    private fun button(
        value: String,
        primary: Boolean = false,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = value
            textSize = 14f
            isAllCaps = false

            setTextColor(
                if (primary) {
                    Color.rgb(10, 25, 20)
                } else {
                    Color.WHITE
                }
            )

            background = rounded(
                if (primary) accentColor else controlColor
            )

            setPadding(
                dp(12),
                dp(10),
                dp(12),
                dp(10)
            )

            minHeight = dp(48)

            setOnClickListener {
                action()
            }
        }
    }

    private fun column(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
    }

    private fun row(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
    }

    private fun LinearLayout.addBlock(
        child: View,
        marginTop: Int = 10,
        height: Int = ViewGroup.LayoutParams.WRAP_CONTENT
    ) {
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            height
        )

        params.topMargin = dp(marginTop)

        addView(child, params)
    }

    private fun LinearLayout.addWeighted(
        child: View,
        margin: Int = 3
    ) {
        val params = LinearLayout.LayoutParams(
            0,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            1f
        )

        params.setMargins(
            dp(margin),
            0,
            dp(margin),
            0
        )

        addView(child, params)
    }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor

        fen = savedInstanceState?.getString("fen")
            ?: prefs.getString("fen", INITIAL_FEN)
            ?: INITIAL_FEN

        uci = savedInstanceState?.getString("uci")
            ?: prefs.getString("uci", "e2e4")
            ?: "e2e4"

        selectedTab = savedInstanceState
            ?.getInt("tab", 0)
            ?.coerceIn(0, 2)
            ?: 0

        if (savedInstanceState?.getBoolean("preview") == true) {
            showPreview()
        } else {
            showLauncher()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("fen", fen)
        outState.putString("uci", uci)
        outState.putBoolean("preview", previewEnabled)
        outState.putInt("tab", selectedTab)

        super.onSaveInstanceState(outState)
    }

    private fun showLauncher() {
        previewEnabled = false
        panel = null

        root = FrameLayout(this).apply {
            setBackgroundColor(backgroundColor)
        }

        val content = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL

            setPadding(
                dp(24),
                dp(24),
                dp(24),
                dp(24)
            )
        }

        val logo = text(
            "МЧ",
            34f,
            accentColor,
            true
        ).apply {
            gravity = Gravity.CENTER
            background = rounded(panelColor, 28)
        }

        content.addView(
            logo,
            LinearLayout.LayoutParams(
                dp(100),
                dp(100)
            )
        )

        content.addBlock(
            text(
                TITLE,
                28f,
                Color.WHITE,
                true
            ).apply {
                gravity = Gravity.CENTER
            },
            22
        )

        content.addBlock(
            text(
                "Шахматная панель",
                15f,
                secondaryColor
            ).apply {
                gravity = Gravity.CENTER
            },
            6
        )

        content.addBlock(
            button(
                "⚡ ОТКРЫТЬ ИГРУ",
                true
            ) {
                launchGame()
            },
            30,
            dp(56)
        )

        content.addBlock(
            button("Открыть стенд оверлея") {
                showPreview()
            },
            12,
            dp(52)
        )

        content.addBlock(
            button("Отключить подсветку") {
                prefs.edit()
                    .putBoolean("enabled", false)
                    .apply()

                toast("Подсветка отключена")
            },
            12,
            dp(52)
        )

        content.addBlock(
            text(
                "Стенд работает внутри этого приложения. " +
                    "Игра запускается отдельно.",
                13f,
                secondaryColor
            ).apply {
                gravity = Gravity.CENTER
            },
            22
        )

        root.addView(
            content,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        setContentView(root)
    }

    private fun launchGame() {
        val launchIntent =
            packageManager.getLaunchIntentForPackage(
                GAME_PACKAGE
            )

        if (launchIntent == null) {
            toast("Игра не найдена: $GAME_PACKAGE")
            return
        }

        try {
            startActivity(launchIntent)
        } catch (error: RuntimeException) {
            toast(
                "Ошибка запуска: " +
                    (error.message ?: error.javaClass.simpleName)
            )
        }
    }

    private fun showPreview() {
        previewEnabled = true
        panel = null

        root = FrameLayout(this).apply {
            setBackgroundColor(backgroundColor)
        }

        board = ChessBoardView(this)

        root.addView(
            board,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        status = text(
            "",
            15f,
            Color.WHITE,
            true
        ).apply {
            gravity = Gravity.CENTER
            background = rounded(panelColor)

            setPadding(
                dp(12),
                dp(12),
                dp(12),
                dp(12)
            )
        }

        val statusParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP
        )

        statusParams.setMargins(
            dp(12),
            dp(12),
            dp(12),
            0
        )

        root.addView(status, statusParams)

        val back = button("← В лаунчер") {
            showLauncher()
        }

        val backParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(50),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        )

        backParams.bottomMargin = dp(20)

        root.addView(back, backParams)

        createBubble()

        setContentView(root)

        refreshPreview()
    }

    private fun createBubble() {
        bubble = text(
            "МЧ",
            15f,
            Color.rgb(8, 30, 20),
            true
        ).apply {
            gravity = Gravity.CENTER
            elevation = dp(32).toFloat()
            background = rounded(accentColor, 40)
            maxLines = 2
            isClickable = true

            setOnClickListener {
                togglePanel()
            }
        }

        val params = FrameLayout.LayoutParams(
            dp(72),
            dp(72)
        )

        root.addView(bubble, params)

        bubble.post {
            val maxX = (root.width - bubble.width)
                .coerceAtLeast(0)
                .toFloat()

            val maxY = (root.height - bubble.height)
                .coerceAtLeast(0)
                .toFloat()

            bubble.x = prefs.getFloat(
                "bubble_x",
                dp(16).toFloat()
            ).coerceIn(0f, maxX)

            bubble.y = prefs.getFloat(
                "bubble_y",
                dp(90).toFloat()
            ).coerceIn(0f, maxY)

            bubble.bringToFront()
        }

        val slop = ViewConfiguration.get(this)
            .scaledTouchSlop

        var startRawX = 0f
        var startRawY = 0f
        var startX = 0f
        var startY = 0f
        var dragging = false

        bubble.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY

                    startX = view.x
                    startY = view.y

                    dragging = false

                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val deltaX = event.rawX - startRawX
                    val deltaY = event.rawY - startRawY

                    if (
                        abs(deltaX) > slop ||
                        abs(deltaY) > slop
                    ) {
                        dragging = true
                    }

                    if (dragging) {
                        val maxX = (root.width - view.width)
                            .coerceAtLeast(0)
                            .toFloat()

                        val maxY = (root.height - view.height)
                            .coerceAtLeast(0)
                            .toFloat()

                        view.x = (startX + deltaX)
                            .coerceIn(0f, maxX)

                        view.y = (startY + deltaY)
                            .coerceIn(0f, maxY)
                    }

                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        prefs.edit()
                            .putFloat("bubble_x", view.x)
                            .putFloat("bubble_y", view.y)
                            .apply()
                    } else {
                        view.performClick()
                    }

                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    true
                }

                else -> false
            }
        }
    }

    private fun refreshPreview() {
        if (!previewEnabled) return

        board.playBlack =
            prefs.getBoolean("black", false)

        board.invertTurn =
            prefs.getBoolean("invert", false)

        board.rainbow =
            prefs.getBoolean("rainbow", false)

        board.calibration =
            prefs.getBoolean("calibration", false)

        board.offsetY =
            prefs.getInt("offset_y", 0).toFloat()

        val savedStyle = prefs.getString(
            "style",
            HighlightStyle.ARROW.name
        )

        board.style = HighlightStyle.values()
            .firstOrNull { it.name == savedStyle }
            ?: HighlightStyle.ARROW

        board.side = ChessLogic.sideFromFen(fen)

        val enabled = prefs.getBoolean(
            "enabled",
            true
        )

        val parsedMove = ChessLogic.parseUci(uci)

        board.move = if (enabled) parsedMove else null

        val actualSide = ChessLogic.effectiveSide(
            board.side,
            board.invertTurn
        )

        val playerTurn = ChessLogic.isPlayerTurn(
            board.side,
            board.playBlack,
            board.invertTurn
        )

        val sideName = when (actualSide) {
            Side.WHITE -> "белых"
            Side.BLACK -> "чёрных"
            Side.UNKNOWN -> "не определён"
        }

        when {
            !enabled -> {
                status.text = "Подсветка отключена"
                bubble.text = "МЧ"
            }

            actualSide == Side.UNKNOWN -> {
                status.text = "Очередь хода не определена"
                bubble.text = "МЧ"
            }

            !playerTurn -> {
                status.text = "Ход соперника · ход $sideName"
                bubble.text = "ход\nврага"
            }

            parsedMove == null -> {
                status.text = "Некорректная запись хода"
                bubble.text = "МЧ"
            }

            else -> {
                status.text =
                    "Ваш ход · ${parsedMove.uci} · ход $sideName"

                bubble.text = parsedMove.uci
            }
        }

        board.invalidate()
    }

    private fun togglePanel() {
        if (panel != null) {
            closePanel()
        } else {
            openPanel()
        }
    }

    private fun closePanel() {
        panel?.let {
            root.removeView(it)
        }

        panel = null

        bubble.bringToFront()
    }

    private fun openPanel() {
        closePanel()

        val container = column().apply {
            background = rounded(panelColor, 22)

            elevation = dp(28).toFloat()

            setPadding(
                dp(14),
                dp(14),
                dp(14),
                dp(14)
            )

            isClickable = true
        }

        panel = container

        val header = row()

        header.addWeighted(
            text(
                TITLE,
                19f,
                Color.WHITE,
                true
            )
        )

        header.addView(
            button("✕") {
                closePanel()
            },
            LinearLayout.LayoutParams(
                dp(52),
                dp(46)
            )
        )

        container.addBlock(header, 0)

        val tabs = row()

        listOf(
            "Партия",
            "Вид",
            "Функции"
        ).forEachIndexed { index, title ->
            tabs.addWeighted(
                button(
                    title,
                    selectedTab == index
                ) {
                    selectedTab = index
                    openPanel()
                }.apply {
                    textSize = 12f

                    setPadding(
                        dp(3),
                        dp(8),
                        dp(3),
                        dp(8)
                    )
                }
            )
        }

        container.addBlock(tabs, 12)

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = false
        }

        val content = column()

        when (selectedTab) {
            0 -> buildGameTab(content)
            1 -> buildAppearanceTab(content)
            2 -> buildFunctionsTab(content)
        }

        scroll.addView(
            content,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        container.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                topMargin = dp(10)
            }
        )

        val availableWidth = root.width
            .coerceAtLeast(dp(200))

        val availableHeight = root.height
            .coerceAtLeast(dp(250))

        val panelWidth = minOf(
            dp(390),
            availableWidth - dp(24)
        )

        val panelHeight = minOf(
            dp(580),
            availableHeight - dp(48)
        )

        root.addView(
            container,
            FrameLayout.LayoutParams(
                panelWidth,
                panelHeight,
                Gravity.CENTER
            )
        )

        container.bringToFront()
        bubble.bringToFront()
    }

    private fun addToggle(
        parent: LinearLayout,
        title: String,
        key: String,
        defaultValue: Boolean
    ) {
        val control = Switch(this).apply {
            text = title
            textSize = 14f
            setTextColor(Color.WHITE)

            gravity = Gravity.CENTER_VERTICAL

            minHeight = dp(48)

            setPadding(
                dp(8),
                dp(4),
                dp(8),
                dp(4)
            )

            isChecked = prefs.getBoolean(
                key,
                defaultValue
            )

            setOnCheckedChangeListener { _, checked ->
                prefs.edit()
                    .putBoolean(key, checked)
                    .apply()

                refreshPreview()
            }
        }

        parent.addBlock(control, 4)
    }

    private fun buildGameTab(content: LinearLayout) {
        content.addBlock(
            text(
                "Позиция стенда",
                16f,
                accentColor,
                true
            ),
            4
        )

        addToggle(
            content,
            "Подсветка включена",
            "enabled",
            true
        )

        addToggle(
            content,
            "Я играю за чёрных",
            "black",
            false
        )

        addToggle(
            content,
            "Инвертировать очередь хода",
            "invert",
            false
        )

        content.addBlock(
            button("Изменить FEN и ход") {
                showPositionDialog()
            }
        )

        content.addBlock(
            button("Сменить очередь хода") {
                val parts = fen.trim()
                    .split(Regex("\\s+"))
                    .toMutableList()

                if (parts.size == 6 &&
                    ChessLogic.sideFromFen(fen) != Side.UNKNOWN
                ) {
                    parts[1] = if (parts[1] == "w") {
                        "b"
                    } else {
                        "w"
                    }

                    fen = parts.joinToString(" ")

                    prefs.edit()
                        .putString("fen", fen)
                        .apply()

                    refreshPreview()
                } else {
                    toast("Некорректный FEN")
                }
            }
        )

        content.addBlock(
            button("Начальная позиция") {
                fen = INITIAL_FEN
                uci = "e2e4"

                prefs.edit()
                    .putString("fen", fen)
                    .putString("uci", uci)
                    .apply()

                refreshPreview()
            }
        )

        content.addBlock(
            text(
                "FEN задаёт очередь хода. " +
                    "UCI задаёт визуализируемое перемещение.",
                13f,
                secondaryColor
            ),
            14
        )
    }

    private fun buildAppearanceTab(content: LinearLayout) {
        content.addBlock(
            text(
                "Стиль подсветки",
                16f,
                accentColor,
                true
            ),
            4
        )

        val currentStyle = prefs.getString(
            "style",
            HighlightStyle.ARROW.name
        )

        HighlightStyle.values().forEach { style ->
            content.addBlock(
                button(
                    style.title,
                    style.name == currentStyle
                ) {
                    prefs.edit()
                        .putString("style", style.name)
                        .apply()

                    refreshPreview()
                    openPanel()
                },
                7
            )
        }

        addToggle(
            content,
            "Радужный режим",
            "rainbow",
            false
        )

        addToggle(
            content,
            "Жёлтая рамка калибровки",
            "calibration",
            false
        )

        val currentOffset = prefs.getInt(
            "offset_y",
            0
        ).coerceIn(-600, 600)

        val label = text(
            "Сдвиг Y: $currentOffset px",
            14f,
            Color.WHITE,
            true
        )

        content.addBlock(label, 12)

        val slider = SeekBar(this).apply {
            max = 1200
            progress = currentOffset + 600

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {

                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        if (!fromUser) return

                        val offset = progress - 600

                        label.text = "Сдвиг Y: $offset px"

                        prefs.edit()
                            .putInt("offset_y", offset)
                            .apply()

                        refreshPreview()
                    }

                    override fun onStartTrackingTouch(
                        seekBar: SeekBar?
                    ) {
                    }

                    override fun onStopTrackingTouch(
                        seekBar: SeekBar?
                    ) {
                    }
                }
            )
        }

        content.addBlock(slider, 6)

        content.addBlock(
            button("Сбросить сдвиг") {
                prefs.edit()
                    .putInt("offset_y", 0)
                    .apply()

                slider.progress = 600
                label.text = "Сдвиг Y: 0 px"

                refreshPreview()
            }
        )

        content.addBlock(
            text(
                "Сдвиг ограничивается видимой областью стенда.",
                12f,
                secondaryColor
            ),
            12
        )
    }

    private fun buildFunctionsTab(content: LinearLayout) {
        content.addBlock(
            text(
                "Диагностика",
                16f,
                accentColor,
                true
            ),
            4
        )

        val actualSide = ChessLogic.effectiveSide(
            ChessLogic.sideFromFen(fen),
            prefs.getBoolean("invert", false)
        )

        val sideText = when (actualSide) {
            Side.WHITE -> "Белые"
            Side.BLACK -> "Чёрные"
            Side.UNKNOWN -> "Неизвестно"
        }

        content.addBlock(
            text(
                "Очередь: $sideText\n" +
                    "Ход UCI: $uci\n" +
                    "Источник позиции: локальный FEN",
                14f,
                Color.WHITE
            ),
            12
        )

        content.addBlock(
            text(
                "Расчёт движком, автоход и изменение " +
                    "оценки бота не подключены.",
                14f,
                secondaryColor
            ),
            18
        )

        content.addBlock(
            button("Проверить пример move=e2e4") {
                val result = ChessLogic.parseMove(
                    "Result(move=e2e4)"
                )

                if (result == null) {
                    toast("Не удалось разобрать ход")
                } else {
                    uci = result.uci

                    prefs.edit()
                        .putString("uci", uci)
                        .apply()

                    refreshPreview()

                    toast("Распознано: ${result.uci}")
                }
            },
            16
        )

        content.addBlock(
            button("Сбросить настройки стенда") {
                prefs.edit()
                    .clear()
                    .apply()

                fen = INITIAL_FEN
                uci = "e2e4"

                selectedTab = 0

                showPreview()
            },
            10
        )
    }

    private fun showPositionDialog() {
        val content = column().apply {
            setPadding(
                dp(20),
                dp(12),
                dp(20),
                dp(12)
            )
        }

        val fenInput = EditText(this).apply {
            hint = "FEN"
            setText(fen)
            setTextColor(Color.WHITE)
            setHintTextColor(secondaryColor)
            maxLines = 5
        }

        val moveInput = EditText(this).apply {
            hint = "UCI, например e2e4"
            setText(uci)
            setTextColor(Color.WHITE)
            setHintTextColor(secondaryColor)
            isSingleLine = true
        }

        content.addBlock(
            text("Позиция FEN", 14f, accentColor, true),
            0
        )

        content.addBlock(fenInput, 4)

        content.addBlock(
            text("Ход UCI", 14f, accentColor, true),
            14
        )

        content.addBlock(moveInput, 4)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Позиция стенда")
            .setView(content)
            .setPositiveButton("Применить", null)
            .setNegativeButton("Отмена", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(
                AlertDialog.BUTTON_POSITIVE
            ).setOnClickListener {
                val newFen = fenInput.text
                    .toString()
                    .trim()

                val newUci = moveInput.text
                    .toString()
                    .trim()

                if (
                    ChessLogic.sideFromFen(newFen) ==
                    Side.UNKNOWN
                ) {
                    fenInput.error = "Некорректный FEN"
                    return@setOnClickListener
                }

                if (ChessLogic.parseUci(newUci) == null) {
                    moveInput.error = "Некорректный UCI"
                    return@setOnClickListener
                }

                fen = newFen
                uci = newUci

                prefs.edit()
                    .putString("fen", fen)
                    .putString("uci", uci)
                    .apply()

                refreshPreview()

                if (panel != null) {
                    openPanel()
                }

                dialog.dismiss()
            }
        }

        dialog.show()
    }

    @Deprecated("Uses the legacy Activity navigation callback")
    override fun onBackPressed() {
        when {
            panel != null -> closePanel()
            previewEnabled -> showLauncher()
            else -> super.onBackPressed()
        }
    }
}
