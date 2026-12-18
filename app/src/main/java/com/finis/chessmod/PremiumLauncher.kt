package com.finis.chessmod

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.roundToInt
import kotlin.random.Random

private fun Context.px(value: Int): Int {
    return (value * resources.displayMetrics.density).roundToInt()
}

private object PremiumColors {
    val background = Color.parseColor("#08090E")
    val gold = Color.parseColor("#F7D58A")
    val brightGold = Color.parseColor("#FFF0C2")
    val darkGold = Color.parseColor("#AE7731")
    val white = Color.parseColor("#F8F5EF")
    val muted = Color.parseColor("#A09FAF")
    val green = Color.parseColor("#67EEB0")
    val red = Color.parseColor("#FF8585")
}

private abstract class AnimatedPremView(
    context: Context
) : View(context) {

    private var startTime = 0L

    protected abstract fun render(
        canvas: Canvas,
        seconds: Float
    )

    final override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (width <= 0 || height <= 0) return

        if (startTime == 0L) {
            startTime = SystemClock.uptimeMillis()
        }

        val seconds = if (ValueAnimator.areAnimatorsEnabled()) {
            (SystemClock.uptimeMillis() - startTime) / 1000f
        } else {
            1f
        }

        render(canvas, seconds)

        if (
            isAttachedToWindow &&
            isShown &&
            windowVisibility == VISIBLE &&
            ValueAnimator.areAnimatorsEnabled()
        ) {
            postInvalidateOnAnimation()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)

        if (visibility == VISIBLE) {
            invalidate()
        }
    }
}

private class PremiumBackground(
    context: Context
) : AnimatedPremView(context) {

    private data class Particle(
        val x: Float,
        val y: Float,
        val radius: Float,
        val speed: Float,
        val phase: Float
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density

    private val random = Random(73621)

    private val particles = List(44) {
        Particle(
            x = random.nextFloat(),
            y = random.nextFloat(),
            radius = 0.5f + random.nextFloat() * 1.5f,
            speed = 0.012f + random.nextFloat() * 0.035f,
            phase = random.nextFloat() * 6.28f
        )
    }

    private val goldGlow = RadialGradient(
        0f,
        0f,
        1f,
        intArrayOf(
            Color.argb(61, 196, 134, 49),
            Color.argb(22, 168, 105, 32),
            Color.TRANSPARENT
        ),
        floatArrayOf(0f, 0.52f, 1f),
        Shader.TileMode.CLAMP
    )

    private val violetGlow = RadialGradient(
        0f,
        0f,
        1f,
        intArrayOf(
            Color.argb(55, 95, 65, 178),
            Color.argb(18, 79, 49, 153),
            Color.TRANSPARENT
        ),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP
    )

    private fun glow(
        canvas: Canvas,
        shader: Shader,
        x: Float,
        y: Float,
        radius: Float
    ) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(radius, radius)

        paint.style = Paint.Style.FILL
        paint.alpha = 255
        paint.shader = shader

        canvas.drawCircle(0f, 0f, 1f, paint)

        paint.shader = null

        canvas.restore()
    }

    override fun render(canvas: Canvas, seconds: Float) {
        val w = width.toFloat()
        val h = height.toFloat()

        canvas.drawColor(PremiumColors.background)

        glow(
            canvas,
            goldGlow,
            w * (0.50f + 0.15f * sin(seconds * 0.23f)),
            h * (0.24f + 0.06f * cos(seconds * 0.29f)),
            w * 0.88f
        )

        glow(
            canvas,
            violetGlow,
            w * (0.87f + 0.12f * cos(seconds * 0.21f)),
            h * 0.76f,
            w * 0.91f
        )

        glow(
            canvas,
            goldGlow,
            w * 0.04f,
            h * (0.90f + 0.04f * sin(seconds * 0.27f)),
            w * 0.55f
        )

        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.55f * density
        paint.color = Color.argb(10, 222, 207, 170)

        val grid = density * 42f

        var x = -h

        while (x < w + h) {
            canvas.drawLine(
                x,
                0f,
                x + h * 0.40f,
                h,
                paint
            )

            x += grid
        }

        paint.style = Paint.Style.FILL

        for (particle in particles) {
            val progress =
                (particle.y + seconds * particle.speed) % 1f

            val y = h * (1f - progress)

            val xParticle =
                particle.x * w +
                    sin(seconds * 0.45f + particle.phase) *
                    density * 12f

            val alpha = (
                45f +
                    95f * (
                        0.5f +
                            0.5f * sin(
                                seconds * 1.35f + particle.phase
                            )
                        )
                ).roundToInt()

            paint.color = Color.argb(
                alpha.coerceIn(0, 255),
                247,
                211,
                143
            )

            canvas.drawCircle(
                xParticle,
                y,
                particle.radius * density,
                paint
            )
        }
    }
}

private class PremiumEmblem(
    context: Context
) : AnimatedPremView(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = RectF()

    private val knight = Path().apply {
        moveTo(29f, 82f)

        cubicTo(
            27f, 70f,
            35f, 60f,
            44f, 53f
        )

        cubicTo(
            51f, 48f,
            53f, 43f,
            51f, 38f
        )

        lineTo(45f, 43f)
        lineTo(36f, 46f)
        lineTo(29f, 53f)
        lineTo(19f, 50f)
        lineTo(16f, 43f)
        lineTo(24f, 32f)
        lineTo(31f, 23f)
        lineTo(40f, 18f)
        lineTo(42f, 8f)
        lineTo(49f, 14f)
        lineTo(56f, 7f)
        lineTo(58f, 17f)

        cubicTo(
            75f, 21f,
            83f, 37f,
            80f, 53f
        )

        cubicTo(
            78f, 64f,
            70f, 71f,
            72f, 82f
        )

        close()
    }

    private val mane = Path().apply {
        moveTo(58f, 25f)

        cubicTo(
            72f, 34f,
            72f, 47f,
            65f, 59f
        )

        cubicTo(
            61f, 65f,
            59f, 70f,
            60f, 77f
        )
    }

    private val goldShader = LinearGradient(
        15f,
        12f,
        80f,
        88f,
        intArrayOf(
            Color.parseColor("#FFF5D4"),
            Color.parseColor("#FFE1A1"),
            Color.parseColor("#D4A34D"),
            Color.parseColor("#FFF0B7"),
            Color.parseColor("#AD742A")
        ),
        floatArrayOf(0f, 0.25f, 0.52f, 0.75f, 1f),
        Shader.TileMode.CLAMP
    )

    private val glowShader = RadialGradient(
        0f,
        0f,
        1f,
        intArrayOf(
            Color.argb(104, 232, 174, 74),
            Color.argb(30, 232, 174, 74),
            Color.TRANSPARENT
        ),
        floatArrayOf(0f, 0.6f, 1f),
        Shader.TileMode.CLAMP
    )

    private fun orbit(
        canvas: Canvas,
        radius: Float,
        angle: Float,
        sweep: Float,
        alpha: Int,
        stroke: Float
    ) {
        ring.set(
            -radius,
            -radius,
            radius,
            radius
        )

        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND

        paint.color = Color.argb(
            alpha,
            249,
            213,
            144
        )

        canvas.drawArc(
            ring,
            angle,
            sweep,
            false,
            paint
        )
    }

    private fun star(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float
    ) {
        paint.shader = null
        paint.color = PremiumColors.brightGold
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = radius * 0.20f

        canvas.drawLine(
            x - radius,
            y,
            x + radius,
            y,
            paint
        )

        canvas.drawLine(
            x,
            y - radius,
            x,
            y + radius,
            paint
        )
    }

    override fun render(canvas: Canvas, seconds: Float) {
        val size = min(width, height).toFloat()

        val centerX = width * 0.5f
        val centerY = height * 0.5f

        canvas.save()

        canvas.translate(centerX, centerY)

        val breathing = 1f + sin(seconds * 1.5f) * 0.028f

        canvas.save()

        val glowRadius = size * 0.48f * breathing

        canvas.scale(glowRadius, glowRadius)

        paint.shader = glowShader
        paint.style = Paint.Style.FILL
        paint.alpha = 255

        canvas.drawCircle(0f, 0f, 1f, paint)

        canvas.restore()

        orbit(
            canvas,
            size * 0.415f,
            0f,
            360f,
            34,
            size * 0.003f
        )

        orbit(
            canvas,
            size * 0.363f,
            0f,
            360f,
            47,
            size * 0.0035f
        )

        orbit(
            canvas,
            size * 0.415f,
            seconds * 18f,
            88f,
            178,
            size * 0.006f
        )

        orbit(
            canvas,
            size * 0.415f,
            seconds * 18f + 180f,
            34f,
            115,
            size * 0.005f
        )

        orbit(
            canvas,
            size * 0.363f,
            -seconds * 24f,
            105f,
            135,
            size * 0.004f
        )

        for (i in 0 until 3) {
            val angle =
                seconds * 0.32f +
                    i * (2f * PI.toFloat() / 3f)

            val radius = size * 0.415f

            val x = cos(angle) * radius
            val y = sin(angle) * radius

            paint.shader = null
            paint.style = Paint.Style.FILL
            paint.color = PremiumColors.brightGold

            canvas.drawCircle(
                x,
                y,
                size * 0.009f,
                paint
            )
        }

        val sparkle =
            size * (0.022f + 0.007f * sin(seconds * 2.7f))

        star(
            canvas,
            -size * 0.32f,
            -size * 0.25f,
            sparkle
        )

        star(
            canvas,
            size * 0.34f,
            size * 0.19f,
            sparkle * 0.8f
        )

        canvas.save()

        canvas.translate(
            0f,
            sin(seconds * 1.65f) * size * 0.018f
        )

        val scale = size * 0.0058f

        canvas.scale(scale, scale)
        canvas.translate(-50f, -50f)

        paint.shader = goldShader
        paint.style = Paint.Style.FILL
        paint.alpha = 255

        canvas.drawPath(knight, paint)

        canvas.drawRoundRect(
            24f,
            80f,
            76f,
            87f,
            2.5f,
            2.5f,
            paint
        )

        canvas.drawRoundRect(
            20f,
            88f,
            80f,
            94f,
            2.5f,
            2.5f,
            paint
        )

        paint.shader = null

        paint.color = Color.parseColor("#513719")
        paint.style = Paint.Style.FILL

        canvas.drawCircle(
            37f,
            29f,
            2.4f,
            paint
        )

        canvas.drawCircle(
            22.5f,
            45f,
            1.25f,
            paint
        )

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.6f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.argb(125, 108, 62, 20)

        canvas.drawPath(mane, paint)

        canvas.restore()
        canvas.restore()
    }
}

private class GoldActionButton(
    context: Context
) : AnimatedPremView(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private val clipPath = Path()

    private var goldShader: Shader? = null
    private var shimmerShader: Shader? = null

    private val bolt = Path().apply {
        moveTo(12f, 0f)
        lineTo(1f, 14f)
        lineTo(8f, 14f)
        lineTo(5f, 24f)
        lineTo(17f, 9f)
        lineTo(10f, 9f)
        close()
    }

    private val density = resources.displayMetrics.density

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Запустить игру"

        elevation = context.px(5).toFloat()
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int
    ) {
        super.onSizeChanged(w, h, oldw, oldh)

        if (w <= 0 || h <= 0) return

        val radius = h * 0.30f

        bounds.set(
            0f,
            0f,
            w.toFloat(),
            h.toFloat()
        )

        clipPath.reset()

        clipPath.addRoundRect(
            bounds,
            radius,
            radius,
            Path.Direction.CW
        )

        goldShader = LinearGradient(
            0f,
            0f,
            w.toFloat(),
            h.toFloat(),
            intArrayOf(
                Color.parseColor("#B77D32"),
                Color.parseColor("#EAC174"),
                Color.parseColor("#FFE6AC"),
                Color.parseColor("#E9BE6F"),
                Color.parseColor("#B77C31")
            ),
            floatArrayOf(
                0f,
                0.24f,
                0.50f,
                0.76f,
                1f
            ),
            Shader.TileMode.CLAMP
        )

        shimmerShader = LinearGradient(
            -w * 0.22f,
            0f,
            w * 0.22f,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(135, 255, 255, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun render(canvas: Canvas, seconds: Float) {
        val w = width.toFloat()
        val h = height.toFloat()

        paint.style = Paint.Style.FILL
        paint.shader = goldShader
        paint.alpha = 255

        canvas.drawPath(clipPath, paint)

        canvas.save()
        canvas.clipPath(clipPath)

        val progress = (seconds % 3.8f) / 3.8f

        val center = -w * 0.6f + progress * w * 2.7f

        canvas.translate(center, h * 0.5f)
        canvas.rotate(-19f)

        paint.shader = shimmerShader

        canvas.drawRect(
            -w * 0.24f,
            -h * 2f,
            w * 0.24f,
            h * 2f,
            paint
        )

        canvas.restore()

        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * 1.4f
        paint.color = Color.argb(130, 255, 247, 215)

        canvas.drawPath(clipPath, paint)

        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#241608")
        paint.typeface = Typeface.create(
            "sans-serif-black",
            Typeface.BOLD
        )

        paint.textAlign = Paint.Align.LEFT

        val title = "ЗАПУСТИТЬ ИГРУ"

        paint.textSize = min(
            density * 16f,
            w * 0.051f
        )

        val textWidth = paint.measureText(title)

        val iconWidth = density * 17f
        val gap = density * 10f

        val startX = (w - textWidth - iconWidth - gap) / 2f

        val baseline = h / 2f -
            (paint.ascent() + paint.descent()) / 2f

        canvas.save()

        canvas.translate(
            startX,
            (h - density * 24f) / 2f
        )

        canvas.scale(density, density)

        canvas.drawPath(bolt, paint)

        canvas.restore()

        canvas.drawText(
            title,
            startX + iconWidth + gap,
            baseline,
            paint
        )
    }
}

private class PremiumToggle(
    context: Context,
    initialState: Boolean
) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()

    private var fraction = if (initialState) 1f else 0f

    private var animator: ValueAnimator? = null

    fun update(checked: Boolean) {
        val target = if (checked) 1f else 0f

        animator?.cancel()

        if (!ValueAnimator.areAnimatorsEnabled()) {
            fraction = target
            invalidate()
            return
        }

        animator = ValueAnimator.ofFloat(
            fraction,
            target
        ).apply {
            duration = 240L
            interpolator = DecelerateInterpolator()

            addUpdateListener {
                fraction = it.animatedValue as Float
                invalidate()
            }

            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()

        if (w <= 0f || h <= 0f) return

        val radius = h / 2f

        bounds.set(0f, 0f, w, h)

        paint.style = Paint.Style.FILL

        paint.color = Color.rgb(
            (51f + 184f * fraction).roundToInt(),
            (51f + 143f * fraction).roundToInt(),
            (65f + 52f * fraction).roundToInt()
        )

        canvas.drawRoundRect(
            bounds,
            radius,
            radius,
            paint
        )

        val knobX = radius + fraction * (w - h)

        paint.color = Color.WHITE

        canvas.drawCircle(
            knobX,
            radius,
            radius * 0.74f,
            paint
        )
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null

        super.onDetachedFromWindow()
    }
}

class PremiumLauncher(
    private val activity: Activity,
    private val onLaunchGame: () -> Unit,
    private val onPreview: () -> Unit
) : FrameLayout(activity) {

    private val prefs = activity.getSharedPreferences(
        "chess_mod_settings",
        Context.MODE_PRIVATE
    )

    private val content = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
    }

    private val entranceViews = mutableListOf<View>()

    private lateinit var gameStatus: TextView

    private var enabled = prefs.getBoolean(
        "enabled",
        true
    )

    private fun dp(value: Int): Int = activity.px(value)

    private fun label(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(activity).apply {
            text = value
            textSize = size
            setTextColor(color)

            typeface = Typeface.create(
                if (bold) {
                    "sans-serif-medium"
                } else {
                    "sans-serif"
                },
                if (bold) {
                    Typeface.BOLD
                } else {
                    Typeface.NORMAL
                }
            )

            includeFontPadding = true
        }
    }

    private fun horizontal(): LinearLayout {
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
    }

    private fun glass(): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.argb(224, 37, 37, 47),
                Color.argb(218, 22, 23, 33)
            )
        ).apply {
            cornerRadius = dp(21).toFloat()

            setStroke(
                dp(1),
                Color.argb(40, 246, 220, 167)
            )
        }
    }

    private fun addSection(
        child: View,
        heightDp: Int = -1,
        marginDp: Int = 0
    ) {
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            if (heightDp > 0) {
                dp(heightDp)
            } else {
                ViewGroup.LayoutParams.WRAP_CONTENT
            }
        )

        params.topMargin = dp(marginDp)

        content.addView(child, params)

        entranceViews.add(child)
    }

    private fun weighted(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            0,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            1f
        )
    }

    private fun pressEffect(
        target: View,
        action: () -> Unit
    ) {
        target.isClickable = true
        target.isFocusable = true

        target.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.animate()
                        .scaleX(0.965f)
                        .scaleY(0.965f)
                        .setDuration(100L)
                        .start()
                }

                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(230L)
                        .setInterpolator(
                            OvershootInterpolator(1.5f)
                        )
                        .start()
                }
            }

            false
        }

        target.setOnClickListener {
            it.performHapticFeedback(
                HapticFeedbackConstants.VIRTUAL_KEY
            )

            action()
        }
    }

    private fun buildHeader() {
        val header = horizontal()

        val brand = label(
            "МЧ  /  PREMIUM",
            12f,
            PremiumColors.gold,
            true
        ).apply {
            letterSpacing = 0.12f
        }

        header.addView(brand, weighted())

        val version = try {
            activity.packageManager.getPackageInfo(
                activity.packageName,
                0
            ).versionName ?: "—"
        } catch (_: Exception) {
            "—"
        }

        val badge = label(
            "v$version",
            11f,
            PremiumColors.muted,
            true
        ).apply {
            gravity = Gravity.CENTER

            background = GradientDrawable().apply {
                setColor(Color.argb(100, 46, 44, 57))
                cornerRadius = dp(10).toFloat()
            }

            setPadding(
                dp(13),
                dp(6),
                dp(13),
                dp(6)
            )
        }

        header.addView(badge)

        addSection(header)
    }

    private fun buildHero() {
        val heightDp = resources.configuration.screenHeightDp

        val emblemHeight = when {
            heightDp < 650 -> 158
            heightDp < 760 -> 185
            else -> 220
        }

        val emblem = PremiumEmblem(activity).apply {
            contentDescription = "Золотой шахматный конь"
        }

        addSection(emblem, emblemHeight, 14)

        val title = label(
            "мага Читы уцы",
            33f,
            PremiumColors.gold,
            true
        ).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.01f

            typeface = Typeface.create(
                "sans-serif-black",
                Typeface.BOLD
            )

            addOnLayoutChangeListener {
                view, left, _, right, _, _, _, _, _ ->

                val textView = view as TextView

                if (right > left) {
                    textView.paint.shader = LinearGradient(
                        0f,
                        0f,
                        (right - left).toFloat(),
                        0f,
                        intArrayOf(
                            Color.parseColor("#B98945"),
                            Color.parseColor("#FFE6A7"),
                            Color.parseColor("#FFF5D8"),
                            Color.parseColor("#E7B963"),
                            Color.parseColor("#C18B43")
                        ),
                        null,
                        Shader.TileMode.CLAMP
                    )

                    textView.invalidate()
                }
            }
        }

        addSection(title, marginDp = 1)

        val subtitle = label(
            "CHESS EDITION",
            11f,
            PremiumColors.muted,
            true
        ).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.34f
        }

        addSection(subtitle, marginDp = 5)

        val divider = View(activity).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(135, 229, 185, 108),
                    Color.TRANSPARENT
                )
            )
        }

        addSection(divider, 1, 23)
    }

    private fun buildGameCard() {
        val card = horizontal().apply {
            background = glass()

            setPadding(
                dp(17),
                dp(16),
                dp(17),
                dp(16)
            )
        }

        val icon = label(
            "♟",
            29f,
            PremiumColors.gold
        ).apply {
            gravity = Gravity.CENTER

            background = GradientDrawable().apply {
                cornerRadius = dp(15).toFloat()
                setColor(Color.argb(31, 238, 190, 101))

                setStroke(
                    dp(1),
                    Color.argb(48, 238, 190, 101)
                )
            }
        }

        card.addView(
            icon,
            LinearLayout.LayoutParams(
                dp(48),
                dp(48)
            )
        )

        val details = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(14),
                0,
                dp(2),
                0
            )
        }

        details.addView(
            label(
                "Bored Games Chess",
                15f,
                PremiumColors.white,
                true
            )
        )

        gameStatus = label(
            "Проверка установки…",
            12f,
            PremiumColors.muted
        ).apply {
            setPadding(0, dp(4), 0, 0)
        }

        details.addView(gameStatus)

        card.addView(details, weighted())

        addSection(card, marginDp = 20)

        updateGameStatus()
    }

    private fun updateGameStatus() {
        if (!::gameStatus.isInitialized) return

        val installed = try {
            activity.packageManager.getPackageInfo(
                "com.jacobstinson.chess",
                0
            )

            true
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            false
        }

        if (installed) {
            gameStatus.text = "●  Игра установлена"
            gameStatus.setTextColor(PremiumColors.green)
        } else {
            gameStatus.text = "●  Игра не найдена"
            gameStatus.setTextColor(PremiumColors.red)
        }
    }

    private fun buildActions() {
        val launch = GoldActionButton(activity)

        pressEffect(launch) {
            onLaunchGame()
        }

        addSection(launch, 64, 18)

        val preview = horizontal().apply {
            background = glass()

            setPadding(
                dp(19),
                dp(16),
                dp(19),
                dp(16)
            )
        }

        preview.addView(
            label(
                "◈",
                24f,
                PremiumColors.gold,
                true
            )
        )

        val previewText = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(14),
                0,
                dp(6),
                0
            )
        }

        previewText.addView(
            label(
                "Визуализация",
                15f,
                PremiumColors.white,
                true
            )
        )

        previewText.addView(
            label(
                "Доска и эффекты подсветки",
                11f,
                PremiumColors.muted
            ).apply {
                setPadding(0, dp(3), 0, 0)
            }
        )

        preview.addView(previewText, weighted())

        preview.addView(
            label(
                "›",
                28f,
                PremiumColors.gold
            )
        )

        pressEffect(preview) {
            onPreview()
        }

        addSection(preview, marginDp = 13)

        val toggleCard = horizontal().apply {
            background = glass()

            setPadding(
                dp(19),
                dp(16),
                dp(19),
                dp(16)
            )
        }

        toggleCard.addView(
            label(
                "✦",
                22f,
                PremiumColors.gold
            )
        )

        val toggleText = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(14),
                0,
                dp(6),
                0
            )
        }

        toggleText.addView(
            label(
                "Подсветка",
                15f,
                PremiumColors.white,
                true
            )
        )

        val description = label(
            if (enabled) {
                "Включена на стенде"
            } else {
                "Отключена"
            },
            11f,
            PremiumColors.muted
        ).apply {
            setPadding(0, dp(3), 0, 0)
        }

        toggleText.addView(description)

        toggleCard.addView(toggleText, weighted())

        val toggle = PremiumToggle(
            activity,
            enabled
        )

        toggleCard.addView(
            toggle,
            LinearLayout.LayoutParams(
                dp(48),
                dp(28)
            )
        )

        fun updateDescription() {
            description.text = if (enabled) {
                "Включена на стенде"
            } else {
                "Отключена"
            }

            toggleCard.contentDescription =
                "Подсветка: ${description.text}"
        }

        updateDescription()

        pressEffect(toggleCard) {
            enabled = !enabled

            prefs.edit()
                .putBoolean("enabled", enabled)
                .apply()

            toggle.update(enabled)

            updateDescription()
        }

        addSection(toggleCard, marginDp = 12)
    }

    private fun buildFooter() {
        val footer = label(
            "FINIS  •  PREMIUM",
            10f,
            Color.parseColor("#807C88"),
            true
        ).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.23f
        }

        addSection(footer, marginDp = 25)

        val caption = label(
            "Chess visualization",
            10f,
            Color.parseColor("#777381")
        ).apply {
            gravity = Gravity.CENTER
        }

        addSection(caption, marginDp = 6)
    }

    private fun animateEntrance() {
        if (!ValueAnimator.areAnimatorsEnabled()) return

        entranceViews.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = dp(21).toFloat()

            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(520L)
                .setStartDelay(index * 65L)
                .setInterpolator(
                    DecelerateInterpolator(1.8f)
                )
                .start()
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)

        if (hasWindowFocus) {
            updateGameStatus()
        }
    }

    override fun onDetachedFromWindow() {
        entranceViews.forEach {
            it.animate().cancel()
        }

        super.onDetachedFromWindow()
    }

    init {
        setBackgroundColor(PremiumColors.background)

        val backdrop = PremiumBackground(activity)

        addView(
            backdrop,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false

            overScrollMode = View.OVER_SCROLL_NEVER

            clipToPadding = false
        }

        val center = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER

            setPadding(
                dp(21),
                dp(23),
                dp(21),
                dp(24)
            )
        }

        val screenWidth =
            resources.displayMetrics.widthPixels

        val maxContentWidth = min(
            dp(445),
            (screenWidth - dp(42)).coerceAtLeast(dp(100))
        )

        center.addView(
            content,
            LinearLayout.LayoutParams(
                maxContentWidth,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        scroll.addView(
            center,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        addView(
            scroll,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        buildHeader()
        buildHero()
        buildGameCard()
        buildActions()
        buildFooter()

        animateEntrance()
    }
}
