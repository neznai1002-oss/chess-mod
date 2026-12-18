package com.finis.chessmod

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.InputDevice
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
import java.util.IdentityHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.*

class ChessHook : IXposedHookLoadPackage {

    object Cfg {
        var enabled = true
        var depth = 3                // 1..5
        var autoMove = false
        var autoMethod = 0           // 0 = Свайп (драг), 1 = Тап-тап, 2 = Тап + Свайп
        var speedMode = 0            // 0 = Обычный (500мс), 1 = Пуля (180мс), 2 = Момент (70мс)
        var playBlack = false
        var invertTurn = false       // На случай, если порядок цветов в enum обратный
        var dumbBot = false

        var visualStyle = 0          // 0 = Стрелки, 1 = Квадраты, 2 = Пульс, 3 = Кристалл
        var rainbow = false
        var yOffsetDp = 0
        var showCalibFrame = false

        var colorFrom = Color.parseColor("#00E5A0")
        var colorTo = Color.parseColor("#00C8FF")
        var colorArrow = Color.parseColor("#00E5A0")

        var circleSizeDp = 50
        var hideCircle = false
    }

    private var exploitActive = true
    private var receiverRegistered = false
    private var shownStartToast = false
    private var loggedStateFields = false
    private var currentActivity: WeakReference<Activity>? = null
    private var overlayView: BoardOverlayView? = null
    private var floatingBtn: TextView? = null
    private var menuContainer: FrameLayout? = null

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val calcExecutor by lazy { Executors.newSingleThreadExecutor() }
    private val engineSearchDepth = AtomicInteger(0)

    private val burstLock = Any()
    private val burstArgCounts = IdentityHashMap<Any, Int>()
    private var burstFirstResult: Any? = null
    private var burstLastResult: Any? = null
    private var burstRunnable: Runnable? = null

    private var lastStateKey = ""
    private var lastIsWhiteTurn: Boolean? = null
    private var lastBestFrom: String? = null
    private var lastBestTo: String? = null
    private var lastAutoMovedKey = ""
    private var lastAutoMoveTime = 0L

    private val moveRegex = Regex("move=([a-h][1-8])([a-h][1-8])")
    private val fenTurnRegex = Regex("\\s([wb])\\s[KQkq-]+\\s")
    private val wordTurnRegex = Regex("(?:turn|side|color|active)\\w*\\s*=\\s*(WHITE|BLACK|W|B)", RegexOption.IGNORE_CASE)

    private fun saveInternalState(ctx: Context, active: Boolean) {
        try {
            ctx.applicationContext
                .getSharedPreferences("maga_internal_state", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("active", active)
                .apply()
        } catch (_: Throwable) {}
    }

    private fun loadInternalState(ctx: Context): Boolean {
        return try {
            ctx.applicationContext
                .getSharedPreferences("maga_internal_state", Context.MODE_PRIVATE)
                .getBoolean("active", true)
        } catch (_: Throwable) {
            true
        }
    }

    private fun ensureReceiver(act: Activity) {
        if (receiverRegistered) return
        receiverRegistered = true
        val appCtx = act.applicationContext
        val filter = IntentFilter("com.finis.chessmod.SET_EXPLOIT")
        val rx = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val en = intent?.getBooleanExtra("enabled", true) ?: return
                exploitActive = en
                saveInternalState(appCtx, en)
                mainHandler.post {
                    val cur = currentActivity?.get() ?: return@post
                    if (en) attachUi(cur) else detachUi(cur)
                }
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                XposedHelpers.callMethod(appCtx, "registerReceiver", rx, filter, 2)
            } else {
                appCtx.registerReceiver(rx, filter)
            }
        } catch (t: Throwable) {
            XposedBridge.log("MagaCheat receiver err: ${t.message}")
        }
    }

    private fun applyIntentFlag(act: Activity, intent: Intent?) {
        if (intent != null && intent.hasExtra("maga_exploit")) {
            val flag = intent.getBooleanExtra("maga_exploit", true)
            intent.removeExtra("maga_exploit")
            exploitActive = flag
            saveInternalState(act, flag)
        } else {
            exploitActive = loadInternalState(act)
        }
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.jacobstinson.chess") return
        val cl = lpparam.classLoader
        XposedBridge.log("MagaCheat: loaded in ${lpparam.packageName}")

        try {
            XposedHelpers.findAndHookMethod(
                Activity::class.java, "onNewIntent", Intent::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val act = param.thisObject as? Activity ?: return
                        val newIntent = param.args[0] as? Intent
                        currentActivity = WeakReference(act)
                        ensureReceiver(act)
                        applyIntentFlag(act, newIntent)
                        mainHandler.post {
                            if (exploitActive) attachUi(act) else detachUi(act)
                        }
                    }
                }
            )
        } catch (t: Throwable) {
            XposedBridge.log("MagaCheat onNewIntent err: ${t.message}")
        }

        try {
            XposedHelpers.findAndHookMethod(
                Activity::class.java, "onResume",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val act = param.thisObject as? Activity ?: return
                        currentActivity = WeakReference(act)
                        ensureReceiver(act)
                        applyIntentFlag(act, act.intent)
                        mainHandler.post {
                            if (!shownStartToast) {
                                shownStartToast = true
                                Toast.makeText(act, "мага Читы уцы: активен", Toast.LENGTH_SHORT).show()
                            }
                            if (exploitActive) attachUi(act) else detachUi(act)
                        }
                    }
                }
            )
        } catch (t: Throwable) {
            XposedBridge.log("MagaCheat onResume err: ${t.message}")
        }

        var j0Class: Class<*>? = null
        try {
            j0Class = XposedHelpers.findClass("w0.j0", cl)
            XposedHelpers.findAndHookMethod(
                j0Class, "d",
                "yf.e",
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        engineSearchDepth.incrementAndGet()
                    }
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (engineSearchDepth.decrementAndGet() < 0) engineSearchDepth.set(0)
                    }
                }
            )
        } catch (t: Throwable) {
            XposedBridge.log("MagaCheat j0 hook err: ${t.message}")
        }

        try {
            XposedHelpers.findAndHookMethod(
                "wf.b", cl, "a", "yf.m",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (!exploitActive || !Cfg.dumbBot) return
                        val score = param.result as? Int ?: return
                        param.result = -score
                    }
                }
            )
        } catch (t: Throwable) {
            XposedBridge.log("MagaCheat wf.b hook err: ${t.message}")
        }

        val engineCls = j0Class
        if (engineCls != null) {
            try {
                XposedHelpers.findAndHookMethod(
                    "yf.p", cl, "i", "yf.e", "yf.f", Boolean::class.javaPrimitiveType,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (!exploitActive) return
                            if (!Cfg.enabled && !Cfg.autoMove) return
                            if (engineSearchDepth.get() > 0) return

                            val inputState = param.args[0] ?: return
                            val resultState = param.result ?: return

                            synchronized(burstLock) {
                                if (burstFirstResult == null) burstFirstResult = resultState
                                burstLastResult = resultState
                                burstArgCounts[inputState] = (burstArgCounts[inputState] ?: 0) + 1

                                burstRunnable?.let { mainHandler.removeCallbacks(it) }
                                val r = Runnable { processBurst(engineCls) }
                                burstRunnable = r
                                mainHandler.postDelayed(r, 170L)
                            }
                        }
                    }
                )
            } catch (t: Throwable) {
                XposedBridge.log("MagaCheat yf.p hook err: ${t.message}")
            }
        }
    }

    private fun isMyTurnNow(whiteTurn: Boolean?): Boolean {
        if (whiteTurn == null) return true
        val effectiveWhite = if (Cfg.invertTurn) !whiteTurn else whiteTurn
        return if (Cfg.playBlack) !effectiveWhite else effectiveWhite
    }

    private fun processBurst(j0Class: Class<*>) {
        val realState: Any = synchronized(burstLock) {
            var bestArg: Any? = null
            var bestCount = 0
            for ((st, cnt) in burstArgCounts) {
                if (cnt > bestCount) {
                    bestCount = cnt
                    bestArg = st
                }
            }
            val lastRes = burstLastResult
            val firstRes = burstFirstResult
            burstArgCounts.clear()
            burstFirstResult = null
            burstLastResult = null
            burstRunnable = null

            when {
                bestCount >= 2 && bestArg != null -> bestArg
                lastRes != null -> lastRes
                firstRes != null -> firstRes
                else -> return
            }
        }

        val stateKey = realState.toString()
        if (stateKey == lastStateKey) return
        lastStateKey = stateKey

        val whiteTurn = detectWhiteTurn(realState, stateKey)
        lastIsWhiteTurn = whiteTurn
        val myTurn = isMyTurnNow(whiteTurn)

        if (!myTurn) {
            mainHandler.post {
                val act = currentActivity?.get() ?: return@post
                if (!exploitActive) return@post
                attachUi(act)
                lastBestFrom = null
                lastBestTo = null
                overlayView?.clear()
                floatingBtn?.text = "ход\nврага"
                floatingBtn?.textSize = 10f
            }
            return
        }

        val depth = Cfg.depth.coerceIn(1, 5)
        calcExecutor.execute {
            try {
                val moves = XposedHelpers.callStaticMethod(
                    j0Class, "d", realState, depth, false, 0, 5
                ) as? List<*> ?: return@execute

                val best = moves.firstOrNull()?.toString() ?: return@execute
                val match = moveRegex.find(best) ?: return@execute
                val fromSq = match.groupValues[1]
                val toSq = match.groupValues[2]

                XposedBridge.log("MagaCheat: calc $fromSq->$toSq whiteTurn=$whiteTurn playBlack=${Cfg.playBlack}")

                mainHandler.post {
                    val act = currentActivity?.get() ?: return@post
                    if (!exploitActive) return@post
                    if (!isMyTurnNow(lastIsWhiteTurn)) {
                        overlayView?.clear()
                        return@post
                    }
                    attachUi(act)

                    lastBestFrom = fromSq
                    lastBestTo = toSq

                    val rect = findBoardRect(act)
                    if (Cfg.enabled) {
                        overlayView?.updateMove(rect, fromSq, toSq, Cfg.playBlack)
                    }
                    floatingBtn?.text = "$fromSq\n$toSq"
                    floatingBtn?.textSize = 11f

                    if (Cfg.autoMove && stateKey != lastAutoMovedKey) {
                        val now = System.currentTimeMillis()
                        val delay = when (Cfg.speedMode) {
                            1 -> 180L
                            2 -> 70L
                            else -> 500L
                        }
                        if (now - lastAutoMoveTime > delay + 450L) {
                            lastAutoMoveTime = now
                            lastAutoMovedKey = stateKey
                            performAutoMove(act, rect, fromSq, toSq, Cfg.playBlack, delay)
                        }
                    }
                }
            } catch (e: Throwable) {
                XposedBridge.log("MagaCheat calc err: ${e.message}")
            }
        }
    }

    private fun detectWhiteTurn(stateObj: Any, stateStr: String): Boolean? {
        if (!loggedStateFields) {
            loggedStateFields = true
            try {
                val dump = stateObj.javaClass.declaredFields.joinToString("; ") { f ->
                    f.isAccessible = true
                    val v = try { f.get(stateObj) } catch (_: Throwable) { "?" }
                    val extra = if (v is Enum<*>) " [enum ord=${v.ordinal} name=${v.name}]" else ""
                    "${f.name}:${f.type.simpleName}=${v?.toString()?.take(40)}$extra"
                }
                XposedBridge.log("MagaCheat STATE_DUMP (${stateObj.javaClass.name}): $dump")
            } catch (_: Throwable) {}
        }

        // 1. Строковый FEN или явные названия
        fenTurnRegex.find(stateStr)?.let { return it.groupValues[1] == "w" }
        wordTurnRegex.find(stateStr)?.let {
            val v = it.groupValues[1].uppercase()
            return v == "WHITE" || v == "W"
        }
        if (stateStr.contains("isWhiteTurn=true", true)) return true
        if (stateStr.contains("isWhiteTurn=false", true)) return false

        // 2. Рефлексия по полям yf.e (и 1 уровень вложенности)
        inspectTurnInObject(stateObj, 0)?.let { return it }

        return null
    }

    private fun inspectTurnInObject(obj: Any, level: Int): Boolean? {
        if (level > 1) return null
        var ordinalCandidate: Boolean? = null
        var boolCandidate: Boolean? = null
        val nested = mutableListOf<Any>()

        try {
            for (f in obj.javaClass.declaredFields) {
                f.isAccessible = true
                val v = f.get(obj) ?: continue

                if (v is String) {
                    fenTurnRegex.find(v)?.let { return it.groupValues[1] == "w" }
                } else if (v is Enum<*>) {
                    val enumCls = if (v.javaClass.isEnum) v.javaClass else v.javaClass.superclass
                    val consts = enumCls?.enumConstants
                    if (consts != null && consts.size == 2) {
                        val n = v.name.uppercase()
                        if (n == "WHITE" || n == "W" || n.contains("WHITE")) return true
                        if (n == "BLACK" || n == "B" || n.contains("BLACK")) return false
                        if (ordinalCandidate == null) {
                            ordinalCandidate = (v.ordinal == 0)
                        }
                    }
                } else if (v is Boolean) {
                    val fn = f.name.lowercase()
                    if (fn.contains("white") || fn.contains("turn")) {
                        boolCandidate = v
                    }
                } else if (level == 0 && !f.type.isPrimitive && v !is Number && v !is Collection<*> && v !is Map<*, *>) {
                    val pkg = v.javaClass.name
                    if (!pkg.startsWith("java.") && !pkg.startsWith("android.")) {
                        nested.add(v)
                    }
                }
            }
        } catch (_: Throwable) {}

        if (ordinalCandidate != null) return ordinalCandidate
        if (boolCandidate != null) return boolCandidate
        for (child in nested) {
            inspectTurnInObject(child, level + 1)?.let { return it }
        }
        return null
    }

    private fun refreshDisplayForCurrentSide(act: Activity) {
        val myTurn = isMyTurnNow(lastIsWhiteTurn)
        if (!myTurn) {
            overlayView?.clear()
            floatingBtn?.text = "ход\nврага"
            floatingBtn?.textSize = 10f
        } else {
            val f = lastBestFrom
            val t = lastBestTo
            if (f != null && t != null && Cfg.enabled) {
                overlayView?.updateMove(findBoardRect(act), f, t, Cfg.playBlack)
                floatingBtn?.text = "$f\n$t"
                floatingBtn?.textSize = 11f
            } else {
                floatingBtn?.text = "МЧ"
                floatingBtn?.textSize = 15f
            }
        }
    }

    private fun dp(ctx: Context, v: Int): Int =
        (v * ctx.resources.displayMetrics.density).toInt()

    private fun attachUi(act: Activity) {
        val decor = act.window?.decorView as? FrameLayout ?: return
        decor.post {
            try {
                if (overlayView == null || overlayView?.parent != decor) {
                    (overlayView?.parent as? ViewGroup)?.removeView(overlayView)
                    overlayView = BoardOverlayView(act).apply { z = 998f }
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
                    floatingBtn = createFloatingButton(act, decor).apply { z = 999f }
                    decor.addView(floatingBtn)
                }

                overlayView?.bringToFront()
                floatingBtn?.bringToFront()
                updateCircleAppearance(act)
            } catch (t: Throwable) {
                XposedBridge.log("MagaCheat attachUi err: ${t.message}")
            }
        }
    }

    private fun detachUi(act: Activity) {
        val decor = act.window?.decorView as? FrameLayout ?: return
        decor.post {
            overlayView?.let { decor.removeView(it) }
            floatingBtn?.let { decor.removeView(it) }
            menuContainer?.let { decor.removeView(it) }
            overlayView = null
            floatingBtn = null
            menuContainer = null
        }
    }

    private fun updateCircleAppearance(act: Activity) {
        val btn = floatingBtn ?: return
        val size = dp(act, Cfg.circleSizeDp)
        val lp = btn.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.width = size
        lp.height = size
        btn.layoutParams = lp
        btn.alpha = if (Cfg.hideCircle) 0.12f else 0.94f
    }

    private fun createFloatingButton(act: Activity, decor: FrameLayout): TextView {
        val size = dp(act, Cfg.circleSizeDp)
        val btn = TextView(act).apply {
            text = "МЧ"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#14191F"))
                setStroke(dp(act, 2), Color.parseColor("#00E5A0"))
            }
            elevation = 24f
        }
        val lp = FrameLayout.LayoutParams(size, size).apply {
            leftMargin = dp(act, 14)
            topMargin = dp(act, 110)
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
                    val maxX = (decor.width - v.width).coerceAtLeast(0).toFloat()
                    val maxY = (decor.height - v.height).coerceAtLeast(0).toFloat()
                    v.x = (ev.rawX + dX).coerceIn(0f, maxX)
                    v.y = (ev.rawY + dY).coerceIn(0f, maxY)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(ev.rawX - downX) < 18 && abs(ev.rawY - downY) < 18) {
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
            Cfg.showCalibFrame = false
            overlayView?.invalidate()
            decor.removeView(menuContainer)
            menuContainer = null
            return
        }

        val root = FrameLayout(act).apply {
            setBackgroundColor(Color.argb(135, 0, 0, 0))
            isClickable = true
            z = 1000f
            setOnClickListener { toggleMenu(act, decor) }
        }

        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 16), dp(act, 16), dp(act, 16), dp(act, 16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#161B22"))
                cornerRadius = dp(act, 18).toFloat()
                setStroke(dp(act, 1), Color.parseColor("#00E5A0"))
            }
            isClickable = true
        }

        val header = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(act).apply {
            text = "мага Читы уцы"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00E5A0"))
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
                    setColor(if (i == idx) Color.parseColor("#232C36") else Color.TRANSPARENT)
                    cornerRadius = dp(act, 8).toFloat()
                }
            }
            contentBox.removeAllViews()
            when (idx) {
                0 -> buildMatchTab(act, decor, contentBox)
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
            dp(act, 320),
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
        root.bringToFront()
        menuContainer = root
    }

    private fun addSwitchRow(act: Activity, parent: LinearLayout, label: String, init: Boolean, onChange: (Boolean) -> Unit) {
        val sw = Switch(act).apply {
            text = label
            textSize = 14f
            setTextColor(Color.WHITE)
            isChecked = init
            setPadding(0, dp(act, 7), 0, dp(act, 7))
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }
        parent.addView(sw)
    }

    private fun addChipGroup(act: Activity, parent: LinearLayout, items: List<String>, selected: Int, onSelect: (Int) -> Unit) {
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(act, 5), 0, dp(act, 9))
        }
        val views = mutableListOf<TextView>()
        fun update(sel: Int) {
            views.forEachIndexed { i, tv ->
                tv.setTextColor(if (i == sel) Color.BLACK else Color.WHITE)
                tv.background = GradientDrawable().apply {
                    setColor(if (i == sel) Color.parseColor("#00E5A0") else Color.parseColor("#252D37"))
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

    private fun buildMatchTab(act: Activity, decor: FrameLayout, box: LinearLayout) {
        addSwitchRow(act, box, "Подсказка на доске", Cfg.enabled) {
            Cfg.enabled = it
            if (!it) overlayView?.clear()
        }

        val depthTxt = TextView(act).apply {
            text = "Глубина расчёта: ${Cfg.depth}"
            textSize = 13f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(act, 4), 0, 0)
        }
        val depthSeek = SeekBar(act).apply {
            max = 4
            progress = Cfg.depth - 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    Cfg.depth = p + 1
                    depthTxt.text = "Глубина расчёта: ${Cfg.depth}"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        box.addView(depthTxt)
        box.addView(depthSeek)

        addSwitchRow(act, box, "Автоходьба (Auto-Move)", Cfg.autoMove) { Cfg.autoMove = it }

        box.addView(TextView(act).apply {
            text = "Способ автохода"
            textSize = 12f
            setTextColor(Color.LTGRAY)
        })
        addChipGroup(act, box, listOf("Свайп", "Тап", "Тап+Свайп"), Cfg.autoMethod) {
            Cfg.autoMethod = it
        }

        box.addView(TextView(act).apply {
            text = "Скорость автохода"
            textSize = 12f
            setTextColor(Color.LTGRAY)
        })
        addChipGroup(act, box, listOf("Обычный", "Пуля", "Момент"), Cfg.speedMode) { Cfg.speedMode = it }

        addSwitchRow(act, box, "Я играю за чёрных", Cfg.playBlack) {
            Cfg.playBlack = it
            lastStateKey = ""
            refreshDisplayForCurrentSide(act)
        }

        val btnStep = TextView(act).apply {
            val moveLabel = if (lastBestFrom != null && lastBestTo != null) " ($lastBestFrom → $lastBestTo)" else ""
            text = "▶ Сделать лучший ход сейчас$moveLabel"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0A1014"))
            gravity = Gravity.CENTER
            setPadding(dp(act, 10), dp(act, 11), dp(act, 10), dp(act, 11))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00E5A0"))
                cornerRadius = dp(act, 10).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(act, 6) }
            setOnClickListener {
                val f = lastBestFrom
                val t = lastBestTo
                if (f != null && t != null) {
                    toggleMenu(act, decor)
                    performAutoMove(act, findBoardRect(act), f, t, Cfg.playBlack, 150L)
                } else {
                    Toast.makeText(act, "Сейчас ход соперника или нет расчёта", Toast.LENGTH_SHORT).show()
                }
            }
        }
        box.addView(btnStep)
    }

    private fun buildVisualTab(act: Activity, box: LinearLayout) {
        box.addView(TextView(act).apply {
            text = "Стиль подсветки"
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

        val yTxt = TextView(act).apply {
            text = "Калибровка доски (сдвиг Y): ${Cfg.yOffsetDp} dp"
            textSize = 13f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(act, 10), 0, 0)
        }
        val ySeek = SeekBar(act).apply {
            max = 240
            progress = (Cfg.yOffsetDp + 120).coerceIn(0, 240)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    Cfg.yOffsetDp = p - 120
                    Cfg.showCalibFrame = true
                    yTxt.text = "Калибровка доски (сдвиг Y): ${Cfg.yOffsetDp} dp"
                    overlayView?.updateRectOnly(findBoardRect(act))
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        box.addView(yTxt)
        box.addView(ySeek)
    }

    private fun buildExtraTab(act: Activity, box: LinearLayout) {
        addSwitchRow(act, box, "Инвертировать очередь хода", Cfg.invertTurn) {
            Cfg.invertTurn = it
            lastStateKey = ""
            refreshDisplayForCurrentSide(act)
        }
        addSwitchRow(act, box, "Тупой бот (поддаётся)", Cfg.dumbBot) { Cfg.dumbBot = it }
        addSwitchRow(act, box, "Полупрозрачный кружок", Cfg.hideCircle) {
            Cfg.hideCircle = it
            updateCircleAppearance(act)
        }

        val sizeTxt = TextView(act).apply {
            text = "Размер кружка: ${Cfg.circleSizeDp} dp"
            textSize = 13f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(act, 8), 0, 0)
        }
        val sizeSeek = SeekBar(act).apply {
            max = 40
            progress = (Cfg.circleSizeDp - 32).coerceIn(0, 40)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    Cfg.circleSizeDp = p + 32
                    sizeTxt.text = "Размер кружка: ${Cfg.circleSizeDp} dp"
                    updateCircleAppearance(act)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        box.addView(sizeTxt)
        box.addView(sizeSeek)

        val btnCloseOverlay = TextView(act).apply {
            text = "✕ Выключить оверлей"
            textSize = 13f
            setTextColor(Color.parseColor("#FF6B6B"))
            gravity = Gravity.CENTER
            setPadding(dp(act, 10), dp(act, 12), dp(act, 10), dp(act, 12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2A1B1E"))
                cornerRadius = dp(act, 10).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(act, 14) }
            setOnClickListener {
                exploitActive = false
                saveInternalState(act, false)
                detachUi(act)
            }
        }
        box.addView(btnCloseOverlay)
    }

    private fun findBoardRect(act: Activity): Rect {
        val decor = act.window.decorView
        val offsetPx = dp(act, Cfg.yOffsetDp)
        val found = findSquareView(decor, decor.width)
        if (found != null) {
            val loc = IntArray(2)
            found.getLocationInWindow(loc)
            return Rect(loc[0], loc[1] + offsetPx, loc[0] + found.width, loc[1] + found.height + offsetPx)
        }
        val w = decor.width
        val top = (decor.height - w) / 2 + offsetPx
        return Rect(0, top, w, top + w)
    }

    private fun findSquareView(v: View, screenW: Int): View? {
        if (v is BoardOverlayView || v == floatingBtn || v == menuContainer || v.visibility != View.VISIBLE) return null
        if (v.width > screenW * 0.85 && abs(v.width - v.height) < 30) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val res = findSquareView(v.getChildAt(i), screenW)
                if (res != null) return res
            }
        }
        return null
    }

    private fun findComposeView(v: View): View? {
        if (v is BoardOverlayView || v == floatingBtn || v == menuContainer) return null
        val name = v.javaClass.name
        if (name.contains("AndroidComposeView")) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val res = findComposeView(v.getChildAt(i))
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

    private fun obtainTouch(downTime: Long, eventTime: Long, action: Int, x: Float, y: Float): MotionEvent {
        val props = arrayOf(MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_FINGER
        })
        val coords = arrayOf(MotionEvent.PointerCoords().apply {
            this.x = x
            this.y = y
            pressure = if (action == MotionEvent.ACTION_UP) 0.0f else 1.0f
            size = 0.2f
            touchMajor = 14f
            touchMinor = 14f
        })
        return MotionEvent.obtain(
            downTime, eventTime, action, 1, props, coords,
            0, 0, 1.0f, 1.0f, 1, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
        )
    }

    private fun dispatchToGame(act: Activity, action: Int, downTime: Long, eventTime: Long, winX: Float, winY: Float) {
        val compose = findComposeView(act.window.decorView)
        if (compose != null) {
            val loc = IntArray(2)
            compose.getLocationInWindow(loc)
            val ev = obtainTouch(downTime, eventTime, action, winX - loc[0], winY - loc[1])
            try {
                compose.dispatchTouchEvent(ev)
            } finally {
                ev.recycle()
            }
        } else {
            val ev = obtainTouch(downTime, eventTime, action, winX, winY)
            try {
                act.dispatchTouchEvent(ev)
            } finally {
                ev.recycle()
            }
        }
    }

    private fun sendRealTap(act: Activity, x: Float, y: Float, startDelay: Long) {
        mainHandler.postDelayed({
            val downTime = SystemClock.uptimeMillis()
            dispatchToGame(act, MotionEvent.ACTION_DOWN, downTime, downTime, x, y)
            mainHandler.postDelayed({
                dispatchToGame(act, MotionEvent.ACTION_MOVE, downTime, SystemClock.uptimeMillis(), x + 0.5f, y + 0.5f)
            }, 35L)
            mainHandler.postDelayed({
                dispatchToGame(act, MotionEvent.ACTION_UP, downTime, SystemClock.uptimeMillis(), x, y)
            }, 75L)
        }, startDelay)
    }

    private fun sendRealDrag(act: Activity, x1: Float, y1: Float, x2: Float, y2: Float, startDelay: Long) {
        mainHandler.postDelayed({
            val downTime = SystemClock.uptimeMillis()
            dispatchToGame(act, MotionEvent.ACTION_DOWN, downTime, downTime, x1, y1)

            val steps = 14
            val stepMs = 18L
            val initialHold = 45L
            for (i in 1..steps) {
                val frac = i.toFloat() / steps
                val cx = x1 + (x2 - x1) * frac
                val cy = y1 + (y2 - y1) * frac
                mainHandler.postDelayed({
                    dispatchToGame(act, MotionEvent.ACTION_MOVE, downTime, SystemClock.uptimeMillis(), cx, cy)
                }, initialHold + i * stepMs)
            }
            mainHandler.postDelayed({
                dispatchToGame(act, MotionEvent.ACTION_UP, downTime, SystemClock.uptimeMillis(), x2, y2)
            }, initialHold + (steps + 1) * stepMs + 30L)
        }, startDelay)
    }

    private fun performAutoMove(act: Activity, rect: Rect, fromSq: String, toSq: String, flip: Boolean, delay: Long) {
        val (x1, y1) = squareCenter(rect, fromSq, flip)
        val (x2, y2) = squareCenter(rect, toSq, flip)
        overlayView?.showTouchMarkers(x1, y1, x2, y2)

        when (Cfg.autoMethod) {
            0 -> { // Свайп (драг)
                sendRealDrag(act, x1, y1, x2, y2, delay)
            }
            1 -> { // Тап-тап
                sendRealTap(act, x1, y1, delay)
                sendRealTap(act, x2, y2, delay + 280L)
            }
            else -> { // Тап + Свайп
                sendRealTap(act, x1, y1, delay)
                sendRealTap(act, x2, y2, delay + 260L)
                sendRealDrag(act, x1, y1, x2, y2, delay + 520L)
            }
        }
    }

    class BoardOverlayView(ctx: Context) : View(ctx) {
        private var boardRect: Rect? = null
        private var fromSq: String? = null
        private var toSq: String? = null
        private var flip = false

        private var touchPts: FloatArray? = null
        private val clearTouchRunnable = Runnable {
            touchPts = null
            invalidate()
        }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        init {
            isClickable = false
            isFocusable = false
        }

        override fun onTouchEvent(event: MotionEvent?): Boolean = false

        fun updateMove(rect: Rect, from: String, to: String, isFlip: Boolean) {
            boardRect = rect
            fromSq = from
            toSq = to
            flip = isFlip
            invalidate()
        }

        fun updateRectOnly(rect: Rect) {
            boardRect = rect
            invalidate()
        }

        fun showTouchMarkers(x1: Float, y1: Float, x2: Float, y2: Float) {
            touchPts = floatArrayOf(x1, y1, x2, y2)
            removeCallbacks(clearTouchRunnable)
            postDelayed(clearTouchRunnable, 950L)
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
            val rect = boardRect

            if (rect != null && Cfg.showCalibFrame) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 6f
                paint.color = Color.YELLOW
                paint.alpha = 220
                canvas.drawRect(rect, paint)
            }

            if (rect != null && Cfg.enabled) {
                val f = fromSq
                val t = toSq
                if (f != null && t != null) {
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
                        0 -> {
                            paint.style = Paint.Style.FILL
                            paint.color = cFrom; paint.alpha = 70
                            canvas.drawRoundRect(r1, 8f, 8f, paint)
                            paint.color = cTo; paint.alpha = 85
                            canvas.drawRoundRect(r2, 8f, 8f, paint)

                            paint.style = Paint.Style.STROKE
                            paint.strokeWidth = cell * 0.16f
                            paint.strokeCap = Paint.Cap.ROUND
                            paint.color = cArrow; paint.alpha = 220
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
                        1 -> {
                            paint.style = Paint.Style.FILL
                            paint.color = cFrom; paint.alpha = 125
                            canvas.drawRoundRect(r1, 12f, 12f, paint)
                            paint.color = cTo; paint.alpha = 145
                            canvas.drawRoundRect(r2, 12f, 12f, paint)
                        }
                        2 -> {
                            val pulse = (sin(SystemClock.uptimeMillis() / 220.0).toFloat() + 1f) / 2f
                            val radius = cell * (0.28f + pulse * 0.18f)
                            paint.style = Paint.Style.STROKE
                            paint.strokeWidth = 10f
                            paint.color = cFrom; paint.alpha = 225
                            canvas.drawCircle(r1.centerX(), r1.centerY(), radius, paint)
                            paint.color = cTo; paint.alpha = 225
                            canvas.drawCircle(r2.centerX(), r2.centerY(), radius, paint)
                            postInvalidateOnAnimation()
                        }
                        3 -> {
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

            // Жёлтые прицелы в местах клика автохода
            val pts = touchPts
            if (pts != null) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 6f
                paint.color = Color.YELLOW
                paint.alpha = 240
                canvas.drawCircle(pts[0], pts[1], 24f, paint)
                paint.color = Color.MAGENTA
                canvas.drawCircle(pts[2], pts[3], 24f, paint)
            }
        }
    }
}
