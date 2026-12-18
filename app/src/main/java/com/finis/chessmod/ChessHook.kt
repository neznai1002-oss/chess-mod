package com.finis.chessmod

import android.app.AndroidAppHelper
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

class ChessHook : IXposedHookLoadPackage {

    private val prefs by lazy {
        XSharedPreferences("com.finis.chessmod", "chess_prefs").apply { makeWorldReadable() }
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.jacobstinson.chess") return
        val cl = lpparam.classLoader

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

        // 2. Подсказчик лучшего хода
        val j0Class = XposedHelpers.findClass("w0.j0", cl)
        XposedHelpers.findAndHookMethod(
            "yf.p", cl, "i", "yf.e", "yf.f", Boolean::class.javaPrimitiveType,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    prefs.reload()
                    if (!prefs.getBoolean("best_move", true)) return
                    val newState = param.result ?: return
                    Thread {
                        try {
                            val moves = XposedHelpers.callStaticMethod(
                                j0Class, "d", newState, 3, false, 0, 5
                            ) as? List<*> ?: return@Thread

                            val bestScoreObj = moves.firstOrNull() ?: return@Thread
                            val info = bestScoreObj.toString()

                            Handler(Looper.getMainLooper()).post {
                                val ctx = AndroidAppHelper.currentApplication()
                                Toast.makeText(ctx, "Лучший ход: $info", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Throwable) {
                            XposedBridge.log("ChessHook err: ${e.message}")
                        }
                    }.start()
                }
            }
        )
    }
}
