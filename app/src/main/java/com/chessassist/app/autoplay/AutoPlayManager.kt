package com.chessassist.app.autoplay

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.GestureDescription
import com.chessassist.app.engine.MaiaEngine
import com.chessassist.app.engine.MaiaModel
import com.chessassist.app.engine.StockfishEngine
import kotlinx.coroutines.*
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class AutoPlayManager(
    private val service: AccessibilityService,
    private val stockfishEngine: StockfishEngine,
    private val context: Context,
    boardRect: RectF,
    whiteBottom: Boolean
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())
    private val random = Random()

    private val isPlaying = AtomicBoolean(false)
    private val currentGameJob = AtomicReference<Job?>(null)

    // Shared state for FEN (updated externally by accessibility service)
    @Volatile
    private var currentFen: String = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    @Volatile
    private var boardRect: RectF = boardRect
    @Volatile
    private var whiteBottom: Boolean = whiteBottom

    // Maia engine
    private var maiaEngine: MaiaEngine? = null
    private var maiaModel: MaiaModel = MaiaModel.MAIA_1500

    // Configuration
    var minMoveDelayMs = 500
    var maxMoveDelayMs = 2000
    var jitterMs = 300
    var useSecondBestProbability = 0.1f
    var useMaiaProbability = 0.2f
    var minDepth = 15
    var maxDepth = 25

    fun startAutoPlay() {
        if (isPlaying.getAndSet(true)) return
        val job = scope.launch { autoPlayLoop() }
        currentGameJob.set(job)
    }

    fun stopAutoPlay() {
        isPlaying.set(false)
        currentGameJob.getAndSet(null)?.cancel()
    }

    fun isAutoPlaying(): Boolean = isPlaying.get()

    fun updateFen(fen: String) {
        currentFen = fen
    }

    fun updateBoardGeometry(newBoardRect: RectF, newWhiteBottom: Boolean) {
        boardRect = newBoardRect
        whiteBottom = newWhiteBottom
    }

    fun setMaiaModel(model: MaiaModel) {
        if (maiaModel != model) {
            maiaModel = model
            maiaEngine?.close()
            maiaEngine = MaiaEngine.getInstance(context, model)
        }
    }

    private fun ensureMaiaEngine(): MaiaEngine {
        return maiaEngine ?: run {
            maiaEngine = MaiaEngine.getInstance(context, maiaModel)
            maiaEngine!!
        }
    }

    private suspend fun autoPlayLoop() {
        while (isPlaying.get()) {
            try {
                val fen = currentFen
                if (fen.isEmpty()) {
                    delay(1000)
                    continue
                }

                val legalMoves = stockfishEngine.getLegalMoves(fen)
                if (legalMoves.isEmpty()) {
                    delay(1000)
                    continue
                }

                val move = chooseMove(fen, legalMoves)
                if (move.isNullOrEmpty()) {
                    delay(1000)
                    continue
                }

                val delayMs = calculateHumanDelay()
                delay(delayMs.toLong())

                if (!isPlaying.get()) break

                executeMove(move)

                // Wait for board to update
                delay(500 + random.nextInt(500))

            } catch (e: Exception) {
                Log.e("AutoPlayManager", "Auto-play error", e)
                delay(1000)
            }
        }
    }

    private suspend fun chooseMove(fen: String, legalMoves: List<String>): String? = coroutineScope {
        val depth = minDepth + random.nextInt(maxDepth - minDepth + 1)

        val sfMove = async { getStockfishMove(fen, depth) }
        val maiaMove = async { getMaiaMove(fen, legalMoves) }

        val stockfishResult = sfMove.await()
        val maiaResult = maiaMove.await()

        // Decide which move to use
        val useMaia = random.nextFloat() < useMaiaProbability && maiaResult != null
        val useSecondBest = random.nextFloat() < useSecondBestProbability

        return@coroutineScope when {
            useMaia -> maiaResult
            useSecondBest -> getSecondBestMove(fen) ?: stockfishResult
            else -> stockfishResult
        }
    }

    private suspend fun getStockfishMove(fen: String, depth: Int): String? = withContext(Dispatchers.IO) {
        return@withContext suspendCancellableCoroutine { cont ->
            stockfishEngine.setPosition(fen)
            val callback = object : StockfishEngine.EngineCallback {
                override fun onBestMove(move: String, ponder: String) {
                    cont.resume(move)
                }
                override fun onInfo(depth: Int, seldepth: Int, scoreCp: Int, scoreMate: Int,
                                  nodes: Long, nps: Long, tbhits: Long, timeMs: Int,
                                  pv: String, multipv: Int) {}
            }
            stockfishEngine.initialize(callback)
            stockfishEngine.go(depth = depth, multipv = 1)
        }
    }

    private suspend fun getSecondBestMove(fen: String): String? = withContext(Dispatchers.IO) {
        return@withContext suspendCancellableCoroutine { cont ->
            var secondBest: String? = null
            val callback = object : StockfishEngine.EngineCallback {
                override fun onBestMove(move: String, ponder: String) {
                    if (secondBest == null) secondBest = ponder
                    cont.resume(secondBest ?: move)
                }
                override fun onInfo(depth: Int, seldepth: Int, scoreCp: Int, scoreMate: Int,
                                  nodes: Long, nps: Long, tbhits: Long, timeMs: Int,
                                  pv: String, multipv: Int) {
                    if (multipv == 2) {
                        val moves = pv.split(" ")
                        if (moves.size >= 2) secondBest = moves[1]
                    }
                }
            }
            stockfishEngine.initialize(callback)
            stockfishEngine.go(depth = 20, multipv = 2)
        }
    }

    private suspend fun getMaiaMove(fen: String, legalMoves: List<String>): String? = withContext(Dispatchers.IO) {
        try {
            val engine = ensureMaiaEngine()
            val predictions = engine.predict(fen, legalMoves)
            return@withContext predictions.firstOrNull()?.move
        } catch (e: Exception) {
            Log.e("AutoPlayManager", "Maia prediction failed", e)
            return@withContext null
        }
    }

    private fun calculateHumanDelay(): Int {
        val baseDelay = minMoveDelayMs + random.nextInt(maxMoveDelayMs - minMoveDelayMs + 1)
        val jitter = (random.nextGaussian() * jitterMs).toInt()
        return (baseDelay + jitter).coerceIn(minMoveDelayMs / 2, maxMoveDelayMs * 2)
    }

    private suspend fun executeMove(move: String): Boolean = withContext(Dispatchers.Main) {
        if (move.length < 4) return@withContext false

        val fromSquare = move.substring(0, 2)
        val toSquare = move.substring(2, 4)

        val fromPoint = squareToPoint(boardRect, fromSquare, whiteBottom) ?: return@withContext false
        val toPoint = squareToPoint(boardRect, toSquare, whiteBottom) ?: return@withContext false

        val path = buildGesturePath(fromPoint, toPoint)

        val gestureBuilder = GestureDescription.Builder()
        val stroke = GestureDescription.StrokeDescription(path, 0, 300 + random.nextInt(200))
        gestureBuilder.addStroke(stroke)

        val gesture = gestureBuilder.build()

        return@withContext suspendCancellableCoroutine { cont ->
            val callback = object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription) {
                    cont.resume(true)
                }
                override fun onCancelled(gestureDescription: GestureDescription) {
                    cont.resume(false)
                }
            }
            service.dispatchGesture(gesture, callback, handler)
        }
    }

    private fun buildGesturePath(from: PointF, to: PointF): Path {
        val path = Path()
        path.moveTo(from.x, from.y)

        val midX = (from.x + to.x) / 2 + random.nextFloat() * 20 - 10
        val midY = (from.y + to.y) / 2 + random.nextFloat() * 20 - 10
        path.quadTo(midX, midY, to.x, to.y)

        return path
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

        val sqSize = minOf(boardRect.width(), boardRect.height()) / 8f
        return PointF(
            boardRect.left + f * sqSize + sqSize / 2,
            boardRect.top + r * sqSize + sqSize / 2
        )
    }

    fun shutdown() {
        stopAutoPlay()
        maiaEngine?.close()
        scope.cancel()
    }
}