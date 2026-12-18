package com.finis.chessmod

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        var xposedActive = true
        val prefs = try {
            getSharedPreferences("maga_prefs", Context.MODE_WORLD_READABLE)
        } catch (e: SecurityException) {
            xposedActive = false
            getSharedPreferences("maga_prefs", Context.MODE_PRIVATE)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0D1015"))
            setPadding(dp(28), dp(40), dp(28), dp(40))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(32), dp(24), dp(28))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#161B22"))
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.parseColor("#2A3441"))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val icon = TextView(this).apply {
            text = "♞"
            textSize = 46f
            setTextColor(Color.parseColor("#00E5A0"))
            gravity = Gravity.CENTER
        }

        val title = TextView(this).apply {
            text = "мага Читы уцы"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(6))
        }

        val status = TextView(this).apply {
            text = if (xposedActive) "● LSPosed активен" else "● Включи модуль в LSPosed"
            textSize = 13f
            setTextColor(if (xposedActive) Color.parseColor("#00E5A0") else Color.parseColor("#FF5C5C"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(28))
        }

        val btnExploit = TextView(this).apply {
            text = "⚡ ЗАПУСТИТЬ ЭКСПЛОЙТ"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0A1014"))
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00E5A0"))
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener {
                prefs.edit().putBoolean("exploit_enabled", true).apply()
                val intent = packageManager.getLaunchIntentForPackage("com.jacobstinson.chess")
                if (intent != null) {
                    intent.putExtra("maga_exploit", true)
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    startActivity(intent)
                } else {
                    Toast.makeText(this@MainActivity, "Игра Chess не найдена", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnOff = TextView(this).apply {
            text = "Отключить оверлей"
            textSize = 14f
            setTextColor(Color.parseColor("#8B949E"))
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(6))
            setOnClickListener {
                prefs.edit().putBoolean("exploit_enabled", false).apply()
                Toast.makeText(this@MainActivity, "Оверлей отключён", Toast.LENGTH_SHORT).show()
            }
        }

        card.addView(icon)
        card.addView(title)
        card.addView(status)
        card.addView(btnExploit)
        card.addView(btnOff)
        root.addView(card)
        setContentView(root)
    }
}
