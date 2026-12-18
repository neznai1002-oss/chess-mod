package com.finis.chessmod

import android.app.AndroidAppHelper
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

class ChessHook : IXposedHookLoadPackage {

    private val ENABLE_DUMB_BOT = false   // true = бот поддаётся и сливает фигуры
    private val ENABLE_BEST_MOVE = true   // true = показывает лучший ход в Toast

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.jacobstinson.chess") return
        val cl = lpparam.classLoader

        if (ENABLE_DUMB_BOT) {
            XposedHelpers.findAndHookMethod(
                "wf.b", cl, "a", "yf.m",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val score = param.result as? Int ?: return
                        param.result = -score
                    }
                }
            )
        }

        if (ENABLE_BEST_MOVE) {
            val j0Class = XposedHelpers.findClass("w0.j0", cl)
            XposedHelpers.findAndHookMethod(
                "yf.p", cl, "i", "yf.e", "yf.f", Boolean::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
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
}
