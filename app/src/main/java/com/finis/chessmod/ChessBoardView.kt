package com.finis.chessmod

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class ChessBoardView(
    context: Context
) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val board = RectF()

    private val density = resources.displayMetrics.density

    var playBlack = false
    var invertTurn = false
    var rainbow = false
    var calibration = false
    var offsetY = 0f

    var style = HighlightStyle.ARROW

    var side = Side.UNKNOWN

    var move: ChessMove? = null

    private var availableHeight = 0f

    private fun dp(value: Float): Float = value * density

    private fun updateBoard() {
        val margin = dp(12f)

        val usableWidth =
            (width.toFloat() - margin * 2f).coerceAtLeast(0f)

        availableHeight =
            (height.toFloat() - margin * 2f).coerceAtLeast(0f)

        val size = min(usableWidth, availableHeight)

        val left = (width - size) / 2f
        val baseTop = (height - size) / 2f

        val maxOffset = ((height - size) / 2f)
            .coerceAtLeast(0f)

        val top = baseTop +
            offsetY.coerceIn(-maxOffset, maxOffset)

        board.set(
            left,
            top,
            left + size,
            top + size
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        updateBoard()

        if (board.width() <= 0f) return

        drawBoard(canvas)

        if (calibration) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(3f)
            paint.color = Color.rgb(255, 218, 57)

            canvas.drawRect(board, paint)
        }

        val currentMove = move ?: return

        if (!ChessLogic.isPlayerTurn(
                side,
                playBlack,
                invertTurn
            )
        ) {
            return
        }

        val from = ChessLogic.squareCenter(
            currentMove.from,
            playBlack
        ) ?: return

        val to = ChessLogic.squareCenter(
            currentMove.to,
            playBlack
        ) ?: return

        val x1 = board.left + from.x * board.width()
        val y1 = board.top + from.y * board.height()

        val x2 = board.left + to.x * board.width()
        val y2 = board.top + to.y * board.height()

        val time = SystemClock.uptimeMillis()

        val color = if (rainbow) {
            val hue = (time % 4000L) * 360f / 4000f

            Color.HSVToColor(
                floatArrayOf(hue, 0.95f, 1f)
            )
        } else {
            Color.rgb(42, 255, 174)
        }

        val cell = board.width() / 8f

        when (style) {
            HighlightStyle.ARROW -> {
                drawArrow(
                    canvas,
                    x1,
                    y1,
                    x2,
                    y2,
                    cell,
                    color
                )
            }

            HighlightStyle.SQUARES -> {
                drawSquare(canvas, x1, y1, cell, color)
                drawSquare(canvas, x2, y2, cell, color)
            }

            HighlightStyle.PULSE -> {
                val phase = time % 1200L

                val factor = 0.68f +
                    0.20f * sin(
                        phase * Math.PI * 2.0 / 1200.0
                    ).toFloat()

                drawPulse(
                    canvas,
                    x1,
                    y1,
                    cell * factor * 0.5f,
                    color
                )

                drawPulse(
                    canvas,
                    x2,
                    y2,
                    cell * factor * 0.5f,
                    color
                )
            }

            HighlightStyle.CRYSTAL -> {
                drawCrystal(canvas, x1, y1, cell, color)
                drawCrystal(canvas, x2, y2, cell, color)
            }
        }

        if (rainbow || style == HighlightStyle.PULSE) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawBoard(canvas: Canvas) {
        val cell = board.width() / 8f

        paint.style = Paint.Style.FILL

        for (row in 0 until 8) {
            for (column in 0 until 8) {
                paint.color = if ((row + column) % 2 == 0) {
                    Color.rgb(192, 205, 196)
                } else {
                    Color.rgb(76, 105, 100)
                }

                val left = board.left + column * cell
                val top = board.top + row * cell

                canvas.drawRect(
                    left,
                    top,
                    left + cell,
                    top + cell,
                    paint
                )
            }
        }

        paint.textSize = cell * 0.23f
        paint.textAlign = Paint.Align.LEFT
        paint.style = Paint.Style.FILL

        for (index in 0 until 8) {
            paint.color = Color.rgb(24, 32, 35)

            val file = if (playBlack) {
                'h' - index
            } else {
                'a' + index
            }

            val rank = if (playBlack) {
                index + 1
            } else {
                8 - index
            }

            canvas.drawText(
                file.toString(),
                board.left + index * cell + cell * 0.74f,
                board.bottom - cell * 0.07f,
                paint
            )

            canvas.drawText(
                rank.toString(),
                board.left + cell * 0.07f,
                board.top + index * cell + cell * 0.26f,
                paint
            )
        }
    }

    private fun drawArrow(
        canvas: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        cell: Float,
        color: Int
    ) {
        val angle = atan2(
            (y2 - y1).toDouble(),
            (x2 - x1).toDouble()
        )

        val head = cell * 0.42f

        val shaftEndX =
            x2 - cos(angle).toFloat() * head * 0.55f

        val shaftEndY =
            y2 - sin(angle).toFloat() * head * 0.55f

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = cell * 0.15f
        paint.color = color
        paint.alpha = 225

        canvas.drawLine(
            x1,
            y1,
            shaftEndX,
            shaftEndY,
            paint
        )

        path.reset()

        path.moveTo(x2, y2)

        path.lineTo(
            x2 - head * cos(angle - 0.57).toFloat(),
            y2 - head * sin(angle - 0.57).toFloat()
        )

        path.lineTo(
            x2 - head * cos(angle + 0.57).toFloat(),
            y2 - head * sin(angle + 0.57).toFloat()
        )

        path.close()

        paint.style = Paint.Style.FILL

        canvas.drawPath(path, paint)
        canvas.drawCircle(x1, y1, cell * 0.11f, paint)

        paint.alpha = 255
    }

    private fun drawSquare(
        canvas: Canvas,
        x: Float,
        y: Float,
        cell: Float,
        color: Int
    ) {
        val half = cell * 0.44f

        paint.color = color
        paint.style = Paint.Style.FILL
        paint.alpha = 90

        canvas.drawRoundRect(
            x - half,
            y - half,
            x + half,
            y + half,
            cell * 0.12f,
            cell * 0.12f,
            paint
        )

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2f)
        paint.alpha = 255

        canvas.drawRoundRect(
            x - half,
            y - half,
            x + half,
            y + half,
            cell * 0.12f,
            cell * 0.12f,
            paint
        )
    }

    private fun drawPulse(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float,
        color: Int
    ) {
        paint.color = color
        paint.style = Paint.Style.FILL
        paint.alpha = 80

        canvas.drawCircle(x, y, radius, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(3f)
        paint.alpha = 255

        canvas.drawCircle(x, y, radius, paint)
    }

    private fun drawCrystal(
        canvas: Canvas,
        x: Float,
        y: Float,
        cell: Float,
        color: Int
    ) {
        val radius = cell * 0.40f

        path.reset()

        path.moveTo(x, y - radius)
        path.lineTo(x + radius * 0.75f, y)
        path.lineTo(x, y + radius)
        path.lineTo(x - radius * 0.75f, y)

        path.close()

        paint.color = color
        paint.style = Paint.Style.FILL
        paint.alpha = 115

        canvas.drawPath(path, paint)

        paint.alpha = 255
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2f)

        canvas.drawPath(path, paint)

        canvas.drawLine(
            x,
            y - radius,
            x,
            y + radius,
            paint
        )

        canvas.drawLine(
            x - radius * 0.75f,
            y,
            x + radius * 0.75f,
            y,
            paint
        )
    }
}
