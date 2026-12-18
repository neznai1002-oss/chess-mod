package com.finis.chessmod

import android.app.Activity
import android.app.AndroidAppHelper
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.ref.WeakReference
import kotlin.math.abs

class ChessHook : IXposedHookLoadPackage {

    private val prefs by lazy {
        XSharedPreferences("com.finis.chessmod", "chess_prefs").apply { makeWorldReadable() }
    }

    private var currentActivity: WeakReference<Activity>? = null
    private var overlayView: BoardOverlayView? = null
    private var lastAutoMoveTime = 0L
    private val moveRegex = Regex("move=([a-h][1-8])([a-h][1-8])")

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.jacobstinson.chess") return
        val cl = lpparam.classLoader

        // Запоминаем активное окно игры для отрисовки и автокликов
        XposedHelpers.findAndHookMethod(
            Activity::class.java, "onResume",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val act = param.thisObject as? Activity ?: return
                    currentActivity = WeakReference(act)
                }
            }
        )

        // 1. Тупой бот
        XposedHelpers.findAndHookMethod(
            "wf.b", cl, "a", "yf.m",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    prefs.reload()
                    if (!prefs.getBoolean("dumb_bot", false)) return
                    val score = param.result as? Int ?: return
                    param.result = -score
                }
            }
        )

        // 2. Подсказчик + зелёная подсветка + автоходьба
        val j0Class = XposedHelpers.findClass("w0.j0", cl)
        XposedHelpers.findAndHookMethod(
            "yf.p", cl, "i", "yf.e", "yf.f", Boolean::class.javaPrimitiveType,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    prefs.reload()
                    val showHint = prefs.getBoolean("best_move", true)
                    val autoMove = prefs.getBoolean("auto_move", false)
                    val flipBoard = prefs.getBoolean("play_black", false)
                    if (!showHint && !autoMove) return

                    val newState = param.result ?: return
                    Thread {
                        try {
                            val moves = XposedHelpers.callStaticMethod(
                                j0Class, "d", newState, 3, false, 0, 5
                            ) as? List<*> ?: return@Thread

                            val bestScoreObj = moves.firstOrNull() ?: return@Thread
                            val info = bestScoreObj.toString()
                            val match = moveRegex.find(info) ?: return@Thread
                            val fromSq = match.groupValues[1]
                            val toSq = match.groupValues[2]

                            Handler(Looper.getMainLooper()).post {
                                val act = currentActivity?.get()
                                if (showHint) {
                                    val ctx = AndroidAppHelper.currentApplication()
                                    Toast.makeText(ctx, "Ход: $fromSq → $toSq", Toast.LENGTH_SHORT).show()
                                }
                                if (act != null) {
                                    val boardRect = findBoardRect(act)
                                    if (showHint) {
                                        showGreenOverlay(act, boardRect, fromSq, toSq, flipBoard)
                                    }
                                    if (autoMove) {
                                        val now = System.currentTimeMillis()
                                        if (now - lastAutoMoveTime > 1200) {
                                            lastAutoMoveTime = now
                                            performAutoMove(act, boardRect, fromSq, toSq, flipBoard)
                                        }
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

    private fun findBoardRect(act: Activity): Rect {
        val decor = act.window.decorView
        val found = findSquareView(decor, decor.width)
        if (found != null) {
            val loc = IntArray(2)
            found.getLocationOnScreen(loc)
            return Rect(loc[0], loc[1], loc[0] + found.width, loc[1] + found.height)
        }
        // Запасной вариант: квадрат по ширине экрана в центре
        val w = decor.width
        val top = (decor.height - w) / 2
        return Rect(0, top, w, top + w)
    }

    private fun findSquareView(v: View, screenW: Int): View? {
        if (v is BoardOverlayView || v.visibility != View.VISIBLE) return null
        if (v.width > screenW * 0.8 && abs(v.width - v.height) < 25) {
            return v
        }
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

    private fun showGreenOverlay(act: Activity, rect: Rect, fromSq: String, toSq: String, flip: Boolean) {
        val decor = act.window.decorView as? FrameLayout ?: return
        if (overlayView == null || overlayView?.parent != decor) {
            overlayView = BoardOverlayView(act)
            decor.addView(
                overlayView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
        overlayView?.updateMove(rect, fromSq, toSq, flip)
    }

    private fun performAutoMove(act: Activity, rect: Rect, fromSq: String, toSq: String, flip: Boolean) {
        val (x1, y1) = squareCenter(rect, fromSq, flip)
        val (x2, y2) = squareCenter(rect, toSq, flip)
        val handler = Handler(Looper.getMainLooper())

        handler.postDelayed({ sendTap(act, x1, y1) }, 250)
        handler.postDelayed({ sendTap(act, x2, y2) }, 450)
    }

    private fun sendTap(act: Activity, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(now, now + 40, MotionEvent.ACTION_UP, x, y, 0)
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

        private val fillPaint = Paint().apply {
            color = Color.argb(115, 0, 230, 80)
            style = Paint.Style.FILL
        }
        private val linePaint = Paint().apply {
            color = Color.argb(210, 0, 255, 90)
            strokeWidth = 14f
            strokeCap = Paint.Cap.ROUND
            isAntiAlias = true
        }

        fun updateMove(rect: Rect, from: String, to: String, isFlip: Boolean) {
            boardRect = rect
            fromSq = from
            toSq = to
            flip = isFlip
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val rect = boardRect ?: return
            val f = fromSq ?: return
            val t = toSq ?: return
            val cell = rect.width() / 8f

            fun drawSquare(sq: String): Pair<Float, Float> {
                val col = sq[0] - 'a'
                val row = sq[1] - '1'
                val left = if (!flip) rect.left + col * cell else rect.left + (7 - col) * cell
                val top = if (!flip) rect.top + (7 - row) * cell else rect.top + row * cell
                canvas.drawRect(left, top, left + cell, top + cell, fillPaint)
                return Pair(left + cell / 2f, top + cell / 2f)
            }

            val (x1, y1) = drawSquare(f)
            val (x2, y2) = drawSquare(t)
            canvas.drawLine(x1, y1, x2, y2, linePaint)
        }
    }
}
