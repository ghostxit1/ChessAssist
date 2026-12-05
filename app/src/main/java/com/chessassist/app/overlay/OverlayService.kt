package com.chessassist.app.overlay

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.lifecycle.LifecycleService
import com.chessassist.app.accessibility.ChessAccessibilityService
import com.chessassist.app.autoplay.AutoPlayManager
import com.chessassist.app.engine.MaiaEngine
import com.chessassist.app.engine.MaiaModel
import com.chessassist.app.engine.StockfishEngine
import com.chessassist.app.settings.SettingsManager
import kotlinx.coroutines.*

class OverlayService : LifecycleService() {

    private var windowManager: WindowManager? = null
    private var overlayView: ChessBoardOverlayView? = null
    private var containerView: FrameLayout? = null
    private var windowLayoutParams: WindowManager.LayoutParams? = null

    private val stockfishEngine = StockfishEngine.getInstance()
    private var maiaEngine: MaiaEngine? = null
    private lateinit var settingsManager: SettingsManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val boardDetector = BoardDetector()

    private var currentFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
    private var isWhiteBottom = true
    private var lastBoardRect: android.graphics.RectF? = null
    private var autoPlayManager: AutoPlayManager? = null

    override fun onCreate() {
        super.onCreate()
        settingsManager = SettingsManager.getInstance(this)
        initEngines()
        createOverlayWindow()
        observeSettings()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "UPDATE_BOARD") {
            val boardRect = android.graphics.RectF(
                intent.getFloatExtra("board_rect_left", 0f),
                intent.getFloatExtra("board_rect_top", 0f),
                intent.getFloatExtra("board_rect_right", 0f),
                intent.getFloatExtra("board_rect_bottom", 0f)
            )
            val fen = intent.getStringExtra("fen") ?: ""
            val whiteBottom = intent.getBooleanExtra("white_bottom", true)
            if (fen.isNotEmpty()) {
                updateBoardDetection(boardRect, fen, whiteBottom)
            }
        }
        return START_STICKY
    }

    private fun initEngines() {
        stockfishEngine.initialize(object : StockfishEngine.EngineCallback {
            override fun onBestMove(move: String, ponder: String) {
                scope.launch {
                    updateBestMoveArrow(move, ponder)
                }
            }

            override fun onInfo(
                depth: Int, seldepth: Int, scoreCp: Int, scoreMate: Int,
                nodes: Long, nps: Long, tbhits: Long, timeMs: Int,
                pv: String, multipv: Int
            ) {
                scope.launch {
                    updateEvaluation(scoreCp, scoreMate, pv, multipv)
                }
            }
        })

        val model = MaiaModel.valueOf(settingsManager.maiaModel.value)
        maiaEngine = MaiaEngine.getInstance(this, model)
    }

    private fun observeSettings() {
        // Apply engine settings
        scope.launch {
            settingsManager.engineDepth.collect { depth ->
                // Depth is set per-analysis in requestEngineAnalysis
            }
        }
        scope.launch {
            settingsManager.engineThreads.collect { threads ->
                stockfishEngine.setThreadCount(threads)
            }
        }
        scope.launch {
            settingsManager.ttSize.collect { size ->
                stockfishEngine.setTranspositionTableSize(size)
            }
        }
        scope.launch {
            settingsManager.multipv.collect { mpv ->
                // MultiPV is set per-analysis in requestEngineAnalysis
            }
        }
        // Apply Maia model changes
        scope.launch {
            settingsManager.maiaModel.collect { modelName ->
                val model = try { MaiaModel.valueOf(modelName) } catch (e: Exception) { MaiaModel.MAIA_1500 }
                if (maiaEngine == null || maiaEngine!!::class != MaiaEngine::class) {
                    maiaEngine?.close()
                    maiaEngine = MaiaEngine.getInstance(this@OverlayService, model)
                }
                autoPlayManager?.setMaiaModel(model)
            }
        }
        // Apply overlay display settings
        scope.launch {
            settingsManager.showEvalBar.collect { show ->
                overlayView?.showEvalBar = show
                overlayView?.invalidate()
            }
        }
        scope.launch {
            settingsManager.showWinPercent.collect { show ->
                overlayView?.showWinPercent = show
                overlayView?.invalidate()
            }
        }
        scope.launch {
            settingsManager.showMaiaArrows.collect { show ->
                overlayView?.showMaiaArrows = show
                overlayView?.invalidate()
            }
        }
        scope.launch {
            settingsManager.arrowThickness.collect { thickness ->
                overlayView?.arrowThickness = thickness
                overlayView?.invalidate()
            }
        }
        scope.launch {
            settingsManager.evalBarWidth.collect { width ->
                overlayView?.evalBarWidth = width
                overlayView?.invalidate()
            }
        }
        // Apply auto-play settings
        scope.launch {
            settingsManager.autoPlayEnabled.collect { enabled ->
                if (enabled) {
                    startAutoPlay()
                } else {
                    stopAutoPlay()
                }
            }
        }
        scope.launch {
            settingsManager.minMoveDelay.collect { delay ->
                autoPlayManager?.minMoveDelayMs = delay
            }
        }
        scope.launch {
            settingsManager.maxMoveDelay.collect { delay ->
                autoPlayManager?.maxMoveDelayMs = delay
            }
        }
        scope.launch {
            settingsManager.jitterMs.collect { jitter ->
                autoPlayManager?.jitterMs = jitter
            }
        }
        scope.launch {
            settingsManager.secondBestProb.collect { prob ->
                autoPlayManager?.useSecondBestProbability = prob
            }
        }
        scope.launch {
            settingsManager.maiaProb.collect { prob ->
                autoPlayManager?.useMaiaProbability = prob
            }
        }
    }

    private fun createOverlayWindow() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        containerView = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        overlayView = ChessBoardOverlayView(this)
        containerView?.addView(overlayView)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

        windowLayoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        windowManager?.addView(containerView, windowLayoutParams)
    }

    fun updateBoardDetection(boardRect: android.graphics.RectF, fen: String, whiteBottom: Boolean) {
        lastBoardRect = boardRect
        currentFen = fen
        isWhiteBottom = whiteBottom

        // Update auto-play manager with new FEN and geometry
        autoPlayManager?.updateFen(fen)
        autoPlayManager?.updateBoardGeometry(boardRect, whiteBottom)

        scope.launch {
            overlayView?.updateBoardGeometry(boardRect, whiteBottom)
            requestEngineAnalysis(fen)
        }
    }

    private fun requestEngineAnalysis(fen: String) {
        scope.launch(Dispatchers.IO) {
            val legalMoves = stockfishEngine.getLegalMoves(fen)

            val depth = settingsManager.engineDepth.value
            val multipv = settingsManager.multipv.value

            stockfishEngine.setPosition(fen)
            stockfishEngine.go(depth = depth, multipv = multipv)

            val maiaPredictions = maiaEngine?.predictAsync(fen, legalMoves).await() ?: emptyList()
            scope.launch(Dispatchers.Main) {
                overlayView?.setMaiaPredictions(maiaPredictions)
            }
        }
    }

    private fun startAutoPlay() {
        if (autoPlayManager == null) {
            val service = this as? ChessAccessibilityService ?: return
            // AutoPlayManager needs AccessibilityService reference
            // We use a workaround: get it from the accessibility service singleton
            val accessibilityService = getAccessibilityServiceInstance()
            if (accessibilityService != null && lastBoardRect != null) {
                autoPlayManager = AutoPlayManager(
                    service = accessibilityService,
                    stockfishEngine = stockfishEngine,
                    context = this,
                    boardRect = lastBoardRect!!,
                    whiteBottom = isWhiteBottom
                ).apply {
                    minMoveDelayMs = settingsManager.minMoveDelay.value
                    maxMoveDelayMs = settingsManager.maxMoveDelay.value
                    jitterMs = settingsManager.jitterMs.value
                    useSecondBestProbability = settingsManager.secondBestProb.value
                    useMaiaProbability = settingsManager.maiaProb.value
                    setMaiaModel(try { MaiaModel.valueOf(settingsManager.maiaModel.value) } catch (e: Exception) { MaiaModel.MAIA_1500 })
                }
            }
        }
        autoPlayManager?.startAutoPlay()
    }

    private fun stopAutoPlay() {
        autoPlayManager?.stopAutoPlay()
    }

    private fun getAccessibilityServiceInstance(): ChessAccessibilityService? {
        return ChessAccessibilityService.instance
    }

    private fun updateBestMoveArrow(move: String, ponder: String) {
        if (move.length >= 4) {
            val from = move.substring(0, 2)
            val to = move.substring(2, 4)

            val color = when {
                evaluationMate > 0 || evaluationCp > 200 -> Color.GREEN
                evaluationMate < 0 || evaluationCp < -200 -> Color.RED
                else -> Color.YELLOW
            }

            overlayView?.setBestMove(from, to, color)

            if (ponder.length >= 4) {
                val ponderFrom = ponder.substring(0, 2)
                val ponderTo = ponder.substring(2, 4)
                overlayView?.setAlternativeMoves(
                    listOf(ponderFrom to ponderTo),
                    listOf(Color.argb(180, 100, 200, 255))
                )
            }
        }
    }

    private var evaluationCp = 0
    private var evaluationMate = 0

    private fun updateEvaluation(cp: Int, mate: Int, pv: String, multipv: Int) {
        evaluationCp = cp
        evaluationMate = mate

        val winProb = if (mate != 0) {
            if (mate > 0) 0.99f else 0.01f
        } else {
            (1f + kotlin.math.tanh(cp / 400f)) / 2f
        }

        overlayView?.setEvaluation(cp, mate, winProb)

        if (multipv > 1 && pv.contains(" ")) {
            val moves = pv.split(" ")
            if (moves.size >= 2) {
                val altMoves = mutableListOf<Pair<String, String>>()
                val altColors = mutableListOf<Int>()
                for (i in 1 until minOf(multipv, moves.size)) {
                    val move = moves[i]
                    if (move.length >= 4) {
                        altMoves.add(move.substring(0, 2) to move.substring(2, 4))
                        altColors.add(when {
                            i == 1 -> Color.argb(200, 100, 200, 255)
                            i == 2 -> Color.argb(180, 255, 150, 50)
                            else -> Color.argb(150, 150, 150, 255)
                        })
                    }
                }
                overlayView?.setAlternativeMoves(altMoves, altColors)
            }
        }
    }

    override fun onDestroy() {
        autoPlayManager?.shutdown()
        scope.cancel()
        stockfishEngine.shutdown()
        MaiaEngine.reset()
        windowManager?.let { wm ->
            containerView?.let { wm.removeView(it) }
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

// Simple board detector - finds chess board from accessibility nodes
class BoardDetector {
    fun detectBoardFromNodes(rootNode: android.view.accessibility.AccessibilityNodeInfo?): BoardInfo? {
        // This would scan the accessibility tree for board elements
        // Implementation depends on target apps (Chess.com, Lichess, etc.)
        return null
    }
}

data class BoardInfo(
    val boardRect: android.graphics.RectF,
    val fen: String,
    val whiteBottom: Boolean,
    val packageName: String
)