package com.finis.chessmod

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.ref.WeakReference
import kotlin.math.*

class ChessHook : IXposedHookLoadPackage {

    // Настройки меню (хранятся в памяти и применяются мгновенно)
    object Cfg {
        var enabled = true
        var depth = 3                // Глубина (1..5)
        var autoMove = false         // Автоход
        var speedMode = 0            // 0 = Обычный (600мс), 1 = Пуля (180мс), 2 = Своя
        var customDelayMs = 400L
        var playBlack = false        // Перевернуть доску
        var dumbBot = false          // Тупой бот

        var visualStyle = 0          // 0 = Стрелки, 1 = Квадраты, 2 = Пульс, 3 = Кристалл
        var rainbow = false          // Радужный режим
        var colorFrom = Color.parseColor("#00E5A0")
        var colorTo = Color.parseColor("#00C8FF")
        var colorArrow = Color.parseColor("#7C4DFF")

        var circleSizeDp = 48
        var hideCircle = false
    }

    private var currentActivity: WeakReference<Activity>? = null
    private var overlayView: BoardOverlayView? = null
    private var floatingBtn: TextView? = null
    private var menuContainer: FrameLayout? = null
    private var lastAutoMoveTime = 0L
    private val moveRegex = Regex("move=([a-h][1-8])([a-h][1-8])")

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.jacobstinson.chess") return
        val cl = lpparam.classLoader

        XposedHelpers.findAndHookMethod(
            Activity::class.java, "onResume",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val act = param.thisObject as? Activity ?: return
                    currentActivity = WeakReference(act)
                    Handler(Looper.getMainLooper()).post { attachUi(act) }
                }
            }
        )

        // Тупой бот
        XposedHelpers.findAndHookMethod(
            "wf.b", cl, "a", "yf.m",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!Cfg.dumbBot) return
                    val score = param.result as? Int ?: return
                    param.result = -score
                }
            }
        )

        // Подсказчик + визуал + автоход
        val j0Class = XposedHelpers.findClass("w0.j0", cl)
        XposedHelpers.findAndHookMethod(
            "yf.p", cl, "i", "yf.e", "yf.f", Boolean::class.javaPrimitiveType,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!Cfg.enabled && !Cfg.autoMove) return
                    val newState = param.result ?: return
                    val d = Cfg.depth.coerceIn(1, 5)

                    Thread {
                        try {
                            val moves = XposedHelpers.callStaticMethod(
                                j0Class, "d", newState, d, false, 0, 5
                            ) as? List<*> ?: return@Thread

                            val best = moves.firstOrNull()?.toString() ?: return@Thread
                            val match = moveRegex.find(best) ?: return@Thread
                            val fromSq = match.groupValues[1]
                            val toSq = match.groupValues[2]

                            Handler(Looper.getMainLooper()).post {
                                val act = currentActivity?.get() ?: return@post
                                attachUi(act)
                                val rect = findBoardRect(act)
                                if (Cfg.enabled) {
                                    overlayView?.updateMove(rect, fromSq, toSq, Cfg.playBlack)
                                }
                                if (Cfg.autoMove) {
                                    val now = System.currentTimeMillis()
                                    val delay = when (Cfg.speedMode) {
                                        1 -> 180L
                                        2 -> Cfg.customDelayMs
                                        else -> 600L
                                    }
                                    if (now - lastAutoMoveTime > delay + 500L) {
                                        lastAutoMoveTime = now
                                        performAutoMove(act, rect, fromSq, toSq, Cfg.playBlack, delay)
                                    }
                                }
                            }
                        } catch (e: Throwable) {
                            XposedBridge.log("ChessHook err: ${e.message}")
                        }
                    }.start()
                }
            }
        )
    }

    private fun attachUi(act: Activity) {
        val decor = act.window.decorView as? FrameLayout ?: return

        if (overlayView == null || overlayView?.parent != decor) {
            (overlayView?.parent as? ViewGroup)?.removeView(overlayView)
            overlayView = BoardOverlayView(act)
            decor.addView(
                overlayView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        if (floatingBtn == null || floatingBtn?.parent != decor) {
            (floatingBtn?.parent as? ViewGroup)?.removeView(floatingBtn)
            floatingBtn = createFloatingButton(act, decor)
            decor.addView(floatingBtn)
        }
        updateCircleAppearance(act)
    }

    private fun dp(ctx: Context, v: Int): Int =
        (v * ctx.resources.displayMetrics.density).toInt()

    private fun updateCircleAppearance(act: Activity) {
        val btn = floatingBtn ?: return
        val size = dp(act, Cfg.circleSizeDp)
        val lp = btn.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.width = size
        lp.height = size
        btn.layoutParams = lp
        btn.alpha = if (Cfg.hideCircle) 0.08f else 0.92f
    }

    private fun createFloatingButton(act: Activity, decor: FrameLayout): TextView {
        val size = dp(act, Cfg.circleSizeDp)
        val btn = TextView(act).apply {
            text = "♞"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#1E2428"))
                setStroke(dp(act, 2), Color.parseColor("#00E5A0"))
            }
            elevation = 16f
        }
        val lp = FrameLayout.LayoutParams(size, size).apply {
            leftMargin = dp(act, 16)
            topMargin = dp(act, 120)
        }
        btn.layoutParams = lp

        var dX = 0f
        var dY = 0f
        var downX = 0f
        var downY = 0f

        btn.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    dX = v.x - ev.rawX
                    dY = v.y - ev.rawY
                    downX = ev.rawX
                    downY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    v.x = (ev.rawX + dX).coerceIn(0f, (decor.width - v.width).toFloat())
                    v.y = (ev.rawY + dY).coerceIn(0f, (decor.height - v.height).toFloat())
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(ev.rawX - downX) < 15 && abs(ev.rawY - downY) < 15) {
                        toggleMenu(act, decor)
                    }
                    true
                }
                else -> false
            }
        }
        return btn
    }

    private fun toggleMenu(act: Activity, decor: FrameLayout) {
        if (menuContainer != null && menuContainer?.parent == decor) {
            decor.removeView(menuContainer)
            menuContainer = null
            return
        }

        val root = FrameLayout(act).apply {
            setBackgroundColor(Color.argb(140, 0, 0, 0))
            isClickable = true
            setOnClickListener { toggleMenu(act, decor) }
        }

        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 16), dp(act, 16), dp(act, 16), dp(act, 16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181D20"))
                cornerRadius = dp(act, 16).toFloat()
                setStroke(dp(act, 1), Color.parseColor("#2E383E"))
            }
            isClickable = true
        }

        // Шапка
        val header = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(act).apply {
            text = "ChessMod Menu"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(act).apply {
            text = "✕"
            textSize = 20f
            setTextColor(Color.LTGRAY)
            setPadding(dp(act, 12), dp(act, 4), dp(act, 4), dp(act, 4))
            setOnClickListener { toggleMenu(act, decor) }
        }
        header.addView(title)
        header.addView(closeBtn)
        card.addView(header)

        // Вкладки
        val tabBar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(act, 12), 0, dp(act, 12))
        }
        val contentBox = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
        }

        val tabNames = listOf("Партия", "Вид", "Функции")
        val tabButtons = mutableListOf<TextView>()

        fun selectTab(idx: Int) {
            tabButtons.forEachIndexed { i, tv ->
                tv.setTextColor(if (i == idx) Color.parseColor("#00E5A0") else Color.GRAY)
                tv.background = GradientDrawable().apply {
                    setColor(if (i == idx) Color.parseColor("#253035") else Color.TRANSPARENT)
                    cornerRadius = dp(act, 8).toFloat()
                }
            }
            contentBox.removeAllViews()
            when (idx) {
                0 -> buildMatchTab(act, contentBox)
                1 -> buildVisualTab(act, contentBox)
                2 -> buildExtraTab(act, contentBox)
            }
        }

        tabNames.forEachIndexed { i, name ->
            val tv = TextView(act).apply {
                text = name
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(act, 8), dp(act, 8), dp(act, 8), dp(act, 8))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { selectTab(i) }
            }
            tabButtons.add(tv)
            tabBar.addView(tv)
        }

        card.addView(tabBar)
        card.addView(ScrollView(act).apply { addView(contentBox) })
        selectTab(0)

        val cardLp = FrameLayout.LayoutParams(
            dp(act, 310),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
        root.addView(card, cardLp)
        decor.addView(
            root,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        menuContainer = root
    }

    private fun addSwitchRow(act: Activity, parent: LinearLayout, label: String, init: Boolean, onChange: (Boolean) -> Unit) {
        val sw = Switch(act).apply {
            text = label
            textSize = 15f
            setTextColor(Color.WHITE)
            isChecked = init
            setPadding(0, dp(act, 8), 0, dp(act, 8))
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }
        parent.addView(sw)
    }

    private fun addChipGroup(act: Activity, parent: LinearLayout, items: List<String>, selected: Int, onSelect: (Int) -> Unit) {
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(act, 6), 0, dp(act, 10))
        }
        val views = mutableListOf<TextView>()
        fun update(sel: Int) {
            views.forEachIndexed { i, tv ->
                tv.setTextColor(if (i == sel) Color.BLACK else Color.WHITE)
                tv.background = GradientDrawable().apply {
                    setColor(if (i == sel) Color.parseColor("#00E5A0") else Color.parseColor("#2A3238"))
                    cornerRadius = dp(act, 8).toFloat()
                }
            }
        }
        items.forEachIndexed { i, title ->
            val tv = TextView(act).apply {
                text = title
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dp(act, 6), dp(act, 8), dp(act, 6), dp(act, 8))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(act, 3), 0, dp(act, 3), 0)
                }
                setOnClickListener {
                    update(i)
                    onSelect(i)
                }
            }
            views.add(tv)
            row.addView(tv)
        }
        update(selected)
        parent.addView(row)
    }

    private fun buildMatchTab(act: Activity, box: LinearLayout) {
        addSwitchRow(act, box, "Подсказка на доске", Cfg.enabled) {
            Cfg.enabled = it
            if (!it) overlayView?.clear()
        }

        val depthTxt = TextView(act).apply {
            text = "Точность / Глубина: ${Cfg.depth}"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(act, 6), 0, 0)
        }
        val depthSeek = SeekBar(act).apply {
            max = 4
            progress = Cfg.depth - 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    Cfg.depth = p + 1
                    depthTxt.text = "Точность / Глубина: ${Cfg.depth}"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        box.addView(depthTxt)
        box.addView(depthSeek)

        addSwitchRow(act, box, "Играть автоматически", Cfg.autoMove) { Cfg.autoMove = it }

        box.addView(TextView(act).apply {
            text = "Скорость автохода"
            textSize = 13f
            setTextColor(Color.LTGRAY)
        })
        addChipGroup(act, box, listOf("Обычный", "Пуля", "Своя"), Cfg.speedMode) { Cfg.speedMode = it }

        addSwitchRow(act, box, "Я играю за чёрных", Cfg.playBlack) {
            Cfg.playBlack = it
            overlayView?.invalidate()
        }
    }

    private fun buildVisualTab(act: Activity, box: LinearLayout) {
        box.addView(TextView(act).apply {
            text = "Стиль визуала"
            textSize = 13f
            setTextColor(Color.LTGRAY)
        })
        addChipGroup(act, box, listOf("Стрелки", "Квадраты", "Пульс", "Кристалл"), Cfg.visualStyle) {
            Cfg.visualStyle = it
            overlayView?.invalidate()
        }

        addSwitchRow(act, box, "Радужный режим", Cfg.rainbow) {
            Cfg.rainbow = it
            overlayView?.invalidate()
        }
    }

    private fun buildExtraTab(act: Activity, box: LinearLayout) {
        addSwitchRow(act, box, "Тупой бот (слабые ходы)", Cfg.dumbBot) { Cfg.dumbBot = it }
        addSwitchRow(act, box, "Скрыть кружок (прозрачный)", Cfg.hideCircle) {
            Cfg.hideCircle = it
            updateCircleAppearance(act)
        }

        val sizeTxt = TextView(act).apply {
            text = "Размер кружка: ${Cfg.circleSizeDp} dp"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(act, 8), 0, 0)
        }
        val sizeSeek = SeekBar(act).apply {
            max = 40
            progress = (Cfg.circleSizeDp - 30).coerceIn(0, 40)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    Cfg.circleSizeDp = p + 30
                    sizeTxt.text = "Размер кружка: ${Cfg.circleSizeDp} dp"
                    updateCircleAppearance(act)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        box.addView(sizeTxt)
        box.addView(sizeSeek)
    }

    private fun findBoardRect(act: Activity): Rect {
        val decor = act.window.decorView
        val found = findSquareView(decor, decor.width)
        if (found != null) {
            val loc = IntArray(2)
            found.getLocationOnScreen(loc)
            return Rect(loc[0], loc[1], loc[0] + found.width, loc[1] + found.height)
        }
        val w = decor.width
        val top = (decor.height - w) / 2
        return Rect(0, top, w, top + w)
    }

    private fun findSquareView(v: View, screenW: Int): View? {
        if (v is BoardOverlayView || v == floatingBtn || v == menuContainer || v.visibility != View.VISIBLE) return null
        if (v.width > screenW * 0.8 && abs(v.width - v.height) < 25) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val res = findSquareView(v.getChildAt(i), screenW)
                if (res != null) return res
            }
        }
        return null
    }

    private fun squareCenter(rect: Rect, sq: String, flip: Boolean): Pair<Float, Float> {
        val col = sq[0] - 'a'
        val row = sq[1] - '1'
        val cell = rect.width() / 8f
        val x = if (!flip) rect.left + (col + 0.5f) * cell else rect.left + (7 - col + 0.5f) * cell
        val y = if (!flip) rect.top + (7 - row + 0.5f) * cell else rect.top + (row + 0.5f) * cell
        return Pair(x, y)
    }

    private fun performAutoMove(act: Activity, rect: Rect, fromSq: String, toSq: String, flip: Boolean, delay: Long) {
        val (x1, y1) = squareCenter(rect, fromSq, flip)
        val (x2, y2) = squareCenter(rect, toSq, flip)
        val handler = Handler(Looper.getMainLooper())
        handler.postDelayed({ sendTap(act, x1, y1) }, delay)
        handler.postDelayed({ sendTap(act, x2, y2) }, delay + 160L)
    }

    private fun sendTap(act: Activity, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(now, now + 35, MotionEvent.ACTION_UP, x, y, 0)
        act.dispatchTouchEvent(down)
        act.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    class BoardOverlayView(ctx: Context) : View(ctx) {
        private var boardRect: Rect? = null
        private var fromSq: String? = null
        private var toSq: String? = null
        private var flip = false

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        fun updateMove(rect: Rect, from: String, to: String, isFlip: Boolean) {
            boardRect = rect
            fromSq = from
            toSq = to
            flip = isFlip
            invalidate()
        }

        fun clear() {
            fromSq = null
            toSq = null
            invalidate()
        }

        private fun getActiveColor(base: Int, shift: Float = 0f): Int {
            if (!Cfg.rainbow) return base
            val hue = ((SystemClock.uptimeMillis() / 12f) + shift) % 360f
            return Color.HSVToColor(floatArrayOf(hue, 0.85f, 1f))
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!Cfg.enabled) return
            val rect = boardRect ?: return
            val f = fromSq ?: return
            val t = toSq ?: return
            val cell = rect.width() / 8f

            fun sqPos(sq: String): RectF {
                val col = sq[0] - 'a'
                val row = sq[1] - '1'
                val left = if (!flip) rect.left + col * cell else rect.left + (7 - col) * cell
                val top = if (!flip) rect.top + (7 - row) * cell else rect.top + row * cell
                return RectF(left, top, left + cell, top + cell)
            }

            val r1 = sqPos(f)
            val r2 = sqPos(t)
            val cFrom = getActiveColor(Cfg.colorFrom, 0f)
            val cTo = getActiveColor(Cfg.colorTo, 120f)
            val cArrow = getActiveColor(Cfg.colorArrow, 240f)

            when (Cfg.visualStyle) {
                0 -> { // Стрелки
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = cell * 0.16f
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.color = cArrow
                    paint.alpha = 215
                    canvas.drawLine(r1.centerX(), r1.centerY(), r2.centerX(), r2.centerY(), paint)

                    val angle = atan2((r2.centerY() - r1.centerY()).toDouble(), (r2.centerX() - r1.centerX()).toDouble())
                    val headLen = cell * 0.38f
                    path.reset()
                    path.moveTo(r2.centerX(), r2.centerY())
                    path.lineTo(
                        (r2.centerX() - headLen * cos(angle - PI / 6)).toFloat(),
                        (r2.centerY() - headLen * sin(angle - PI / 6)).toFloat()
                    )
                    path.lineTo(
                        (r2.centerX() - headLen * cos(angle + PI / 6)).toFloat(),
                        (r2.centerY() - headLen * sin(angle + PI / 6)).toFloat()
                    )
                    path.close()
                    paint.style = Paint.Style.FILL
                    canvas.drawPath(path, paint)
                }
                1 -> { // Квадраты
                    paint.style = Paint.Style.FILL
                    paint.color = cFrom; paint.alpha = 120
                    canvas.drawRoundRect(r1, 12f, 12f, paint)
                    paint.color = cTo; paint.alpha = 140
                    canvas.drawRoundRect(r2, 12f, 12f, paint)
                }
                2 -> { // Пульс
                    val pulse = (sin(SystemClock.uptimeMillis() / 220.0).toFloat() + 1f) / 2f
                    val radius = cell * (0.28f + pulse * 0.18f)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 10f
                    paint.color = cFrom; paint.alpha = 220
                    canvas.drawCircle(r1.centerX(), r1.centerY(), radius, paint)
                    paint.color = cTo; paint.alpha = 220
                    canvas.drawCircle(r2.centerX(), r2.centerY(), radius, paint)
                    postInvalidateOnAnimation()
                }
                3 -> { // Кристалл
                    fun drawDiamond(r: RectF, col: Int) {
                        path.reset()
                        path.moveTo(r.centerX(), r.top + cell * 0.12f)
                        path.lineTo(r.right - cell * 0.12f, r.centerY())
                        path.lineTo(r.centerX(), r.bottom - cell * 0.12f)
                        path.lineTo(r.left + cell * 0.12f, r.centerY())
                        path.close()
                        paint.style = Paint.Style.FILL
                        paint.color = col; paint.alpha = 135
                        canvas.drawPath(path, paint)
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = 6f; paint.alpha = 230
                        canvas.drawPath(path, paint)
                    }
                    drawDiamond(r1, cFrom)
                    drawDiamond(r2, cTo)
                }
            }

            if (Cfg.rainbow) postInvalidateOnAnimation()
        }
    }
}
