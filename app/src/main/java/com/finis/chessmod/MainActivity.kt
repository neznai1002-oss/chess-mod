package com.finis.chessmod

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = try {
            getSharedPreferences("chess_prefs", Context.MODE_WORLD_READABLE)
        } catch (e: SecurityException) {
            Toast.makeText(this, "Включи модуль в LSPosed!", Toast.LENGTH_LONG).show()
            getSharedPreferences("chess_prefs", Context.MODE_PRIVATE)
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
            setPadding(60, 100, 60, 60)
        }

        val title = TextView(this).apply {
            text = "ChessMod"
            textSize = 26f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 40)
        }

        fun makeSwitch(label: String, key: String, def: Boolean): Switch {
            return Switch(this).apply {
                text = label
                textSize = 17f
                setTextColor(Color.WHITE)
                isChecked = prefs.getBoolean(key, def)
                setPadding(0, 18, 0, 18)
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean(key, checked).apply()
                }
            }
        }

        val swHint = makeSwitch("Зелёная подсветка + Toast", "best_move", true)
        val swAuto = makeSwitch("Автоходьба (Auto-Move)", "auto_move", false)
        val swBlack = makeSwitch("Я играю за чёрных (перевернуть)", "play_black", false)
        val swBot = makeSwitch("Тупой бот (поддаётся)", "dumb_bot", false)

        val btnLaunch = Button(this).apply {
            text = "Открыть Chess"
            setOnClickListener {
                val intent = packageManager.getLaunchIntentForPackage("com.jacobstinson.chess")
                if (intent != null) startActivity(intent)
                else Toast.makeText(this@MainActivity, "Игра не найдена", Toast.LENGTH_SHORT).show()
            }
        }

        layout.addView(title)
        layout.addView(swHint)
        layout.addView(swAuto)
        layout.addView(swBlack)
        layout.addView(swBot)
        layout.addView(btnLaunch)
        setContentView(layout)
    }
}
