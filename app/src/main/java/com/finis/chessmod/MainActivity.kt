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
            setPadding(0, 0, 0, 50)
        }

        val swHint = Switch(this).apply {
            text = "Подсказчик лучшего хода (Toast)"
            textSize = 18f
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("best_move", true)
            setPadding(0, 20, 0, 20)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("best_move", checked).apply()
            }
        }

        val swBot = Switch(this).apply {
            text = "Тупой бот (поддаётся)"
            textSize = 18f
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("dumb_bot", false)
            setPadding(0, 20, 0, 50)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("dumb_bot", checked).apply()
            }
        }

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
        layout.addView(swBot)
        layout.addView(btnLaunch)
        setContentView(layout)
    }
}
