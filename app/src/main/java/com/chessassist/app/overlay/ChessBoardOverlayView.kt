package com.chessassist.app.overlay

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import com.chessassist.app.engine.MaiaPrediction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ChessBoardOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val arrowHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 36f
        typeface = Typeface.create(Typeface.DEFAULT_BOLD, Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }

    private val evalBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val evalBarBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(180, 30, 30, 30)
    }

    private var boardRect: RectF? = null
    private var squareSize = 0f
    private var boardOrientation = true // true = white at bottom

    // Current best move arrow
    var bestMoveArrow: Pair<String, String>? = null
    var bestMoveColor: Int = Color.GREEN

    // Alternative moves (MultiPV)
    var alternativeArrows: List<Pair<String, String>> = emptyList()
    var alternativeColors: List<Int> = emptyList()

    // Evaluation
    var evaluationCp: Int = 0
    var evaluationMate: Int = 0
    var winProbability: Float = 0.5f

    // Maia predictions
    var maiaPredictions: List<MaiaPrediction> = emptyList()

    // Settings
    var showEvalBar = true
    var showWinPercent = true
    var showMaiaArrows = false
    var arrowThickness = 8f
    var evalBarWidth = 24f

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var animationProgress = 0f
    private var isAnimating = false

    init {
        arrowPaint.strokeWidth = arrowThickness
    }

    fun updateBoardGeometry(boardRect: RectF, orientationWhiteBottom: Boolean) {
        this.boardRect = boardRect
        this.boardOrientation = orientationWhiteBottom
        squareSize = min(boardRect.width(), boardRect.height()) / 8f
        invalidate()
    }

    fun setBestMove(from: String, to: String, color: Int = Color.GREEN) {
        bestMoveArrow = from to to
        bestMoveColor = color
        startArrowAnimation()
    }

    fun setAlternativeMoves(moves: List<Pair<String, String>>, colors: List<Int>) {
        alternativeArrows = moves
        alternativeColors = colors
        invalidate()
    }

    fun setEvaluation(cp: Int, mate: Int, winProb: Float) {
        evaluationCp = cp
        evaluationMate = mate
        winProbability = winProb.coerceIn(0f, 1f)
        invalidate()
    }

    fun setMaiaPredictions(predictions: List<MaiaPrediction>) {
        maiaPredictions = predictions
        invalidate()
    }

    fun clearArrows() {
        bestMoveArrow = null
        alternativeArrows = emptyList()
        alternativeColors = emptyList()
        maiaPredictions = emptyList()
        invalidate()
    }

    private fun startArrowAnimation() {
        isAnimating = true
        animationProgress = 0f
        animateArrow()
    }

    private fun animateArrow() {
        if (!isAnimating) return
        val duration = 600L
        val startTime = System.currentTimeMillis()

        handler.post(object : Runnable {
            override fun run() {
                val elapsed = System.currentTimeMillis() - startTime
                animationProgress = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
                invalidate()
                if (animationProgress < 1f) {
                    handler.postDelayed(this, 16)
                } else {
                    isAnimating = false
                }
            }
        })
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        boardRect?.let { rect ->
            drawEvalBar(canvas, rect)
            drawArrows(canvas)
            drawWinPercent(canvas, rect)
        }
    }

    private fun drawEvalBar(canvas: Canvas, boardRect: RectF) {
        if (!showEvalBar) return

        val barRect = RectF(
            boardRect.right + 12f,
            boardRect.top,
            boardRect.right + 12f + evalBarWidth,
            boardRect.bottom
        )

        // Background
        canvas.drawRoundRect(barRect, 6f, 6f, evalBarBgPaint)

        // Calculate fill based on evaluation
        var fillRatio = 0.5f
        if (evaluationMate != 0) {
            fillRatio = if (evaluationMate > 0) 0.95f else 0.05f
        } else {
            // Convert cp to sigmoid
            fillRatio = (1f + kotlin.math.tanh(evaluationCp / 400f)) / 2f
        }

        // White advantage at bottom (if white at bottom)
        val fillTop = if (boardOrientation) {
            barRect.bottom - (barRect.height() * fillRatio)
        } else {
            barRect.top + (barRect.height() * (1f - fillRatio))
        }

        val fillRect = RectF(barRect.left + 2, fillTop, barRect.right - 2, barRect.bottom - 2)

        // Gradient color based on evaluation
        val color = when {
            evaluationMate > 0 -> Color.rgb(0, 200, 0)
            evaluationMate < 0 -> Color.rgb(200, 0, 0)
            evaluationCp > 100 -> Color.rgb(0, 200, 0)
            evaluationCp < -100 -> Color.rgb(200, 0, 0)
            else -> Color.rgb(255, 180, 0)
        }
        evalBarPaint.color = color

        canvas.drawRoundRect(fillRect, 4f, 4f, evalBarPaint)

        // Center line
        val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(100, 255, 255, 255)
            strokeWidth = 1f
        }
        val centerY = (barRect.top + barRect.bottom) / 2
        canvas.drawLine(barRect.left, centerY, barRect.right, centerY, centerPaint)
    }

    private fun drawArrows(canvas: Canvas) {
        boardRect?.let { rect ->
            // Draw alternative arrows first (behind best move)
            for (i in alternativeArrows.indices) {
                val (from, to) = alternativeArrows[i]
                val color = alternativeColors.getOrElse(i) { Color.argb(150, 100, 100, 255) }
                drawArrow(canvas, rect, from, to, color, 0.6f)
            }

            // Draw best move arrow
            bestMoveArrow?.let { (from, to) ->
                drawArrow(canvas, rect, from, to, bestMoveColor, 1f)
            }

            // Draw Maia prediction arrows if enabled
            if (showMaiaArrows) {
                for ((idx, pred) in maiaPredictions.withIndex()) {
                    if (idx >= 3) break // Top 3
                    val move = pred.move
                    if (move.length >= 4) {
                        val from = move.substring(0, 2)
                        val to = move.substring(2, 4)
                        val alpha = (pred.policyProb * 255).toInt().coerceIn(50, 200)
                        val color = Color.argb(alpha, 100, 200, 255)
                        drawArrow(canvas, rect, from, to, color, 0.5f)
                    }
                }
            }
        }
    }

    private fun drawArrow(canvas: Canvas, boardRect: RectF, from: String, to: String, color: Int, alphaMult: Float) {
        val fromPoint = squareToPoint(boardRect, from, boardOrientation)
        val toPoint = squareToPoint(boardRect, to, boardOrientation)
        if (fromPoint == null || toPoint == null) return

        arrowPaint.color = color
        arrowPaint.alpha = (255 * alphaMult).toInt()
        arrowHeadPaint.color = color
        arrowHeadPaint.alpha = (255 * alphaMult).toInt()

        val dx = toPoint.x - fromPoint.x
        val dy = toPoint.y - fromPoint.y
        val dist = kotlin.math.hypot(dx, dy)
        if (dist < 1f) return

        // Animation progress for drawing
        val animDist = dist * animationProgress
        val endX = fromPoint.x + (dx / dist) * animDist
        val endY = fromPoint.y + (dy / dist) * animDist

        // Cubic bezier curve for natural look
        val ctrlOffset = dist * 0.15f
        val perpX = -dy / dist * ctrlOffset
        val perpY = dx / dist * ctrlOffset
        val midX = (fromPoint.x + endX) / 2 + perpX
        val midY = (fromPoint.y + endY) / 2 + perpY

        val path = Path().apply {
            moveTo(fromPoint.x, fromPoint.y)
            quadTo(midX, midY, endX, endY)
        }

        canvas.drawPath(path, arrowPaint)

        // Arrow head at end (if animation complete or near complete)
        if (animationProgress > 0.7f) {
            val headSize = arrowPaint.strokeWidth * 2.5f
            val angle = kotlin.math.atan2(endY - midY, endX - midX)
            val headX1 = endX - headSize * kotlin.math.cos(angle - kotlin.math.PI / 6)
            val headY1 = endY - headSize * kotlin.math.sin(angle - kotlin.math.PI / 6)
            val headX2 = endX - headSize * kotlin.math.cos(angle + kotlin.math.PI / 6)
            val headY2 = endY - headSize * kotlin.math.sin(angle + kotlin.math.PI / 6)

            val headPath = Path().apply {
                moveTo(endX, endY)
                lineTo(headX1, headY1)
                lineTo(headX2, headY2)
                close()
            }
            canvas.drawPath(headPath, arrowHeadPaint)
        }
    }

    private fun drawWinPercent(canvas: Canvas, boardRect: RectF) {
        if (!showWinPercent) return

        val text = "${(winProbability * 100).roundToInt()}%"
        val x = boardRect.centerX()
        val y = boardRect.top - 20f

        // Shadow
        textPaint.color = Color.argb(180, 0, 0, 0)
        canvas.drawText(text, x + 2, y + 2, textPaint)

        // Main text - color based on advantage
        textPaint.color = when {
            evaluationMate > 0 || evaluationCp > 200 -> Color.rgb(0, 255, 100)
            evaluationMate < 0 || evaluationCp < -200 -> Color.rgb(255, 80, 80)
            else -> Color.rgb(255, 220, 100)
        }
        canvas.drawText(text, x, y, textPaint)
    }

    private fun squareToPoint(boardRect: RectF, square: String, whiteAtBottom: Boolean): PointF? {
        if (square.length != 2) return null
        val file = square[0] - 'a'
        val rank = square[1] - '1'
        if (file !in 0..7 || rank !in 0..7) return null

        val (r, f) = if (whiteAtBottom) {
            rank to file
        } else {
            (7 - rank) to (7 - file)
        }

        return PointF(
            boardRect.left + f * squareSize + squareSize / 2,
            boardRect.top + r * squareSize + squareSize / 2
        )
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacksAndMessages(null)
        isAnimating = false
    }
}