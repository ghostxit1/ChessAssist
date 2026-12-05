package com.chessassist.app.engine

import android.content.Context
import android.util.Log
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegateFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.locks.ReentrantLock

enum class MaiaModel(val rating: Int, val assetName: String) {
    MAIA_1100(1100, "models/maia_1100.tflite"),
    MAIA_1500(1500, "models/maia_1500.tflite"),
    MAIA_1900(1900, "models/maia_1900.tflite")
}

data class MaiaPrediction(
    val move: String,
    val policyProb: Float,
    val winProb: Float,
    val drawProb: Float,
    val lossProb: Float
)

class MaiaEngine private constructor(
    private val context: Context,
    private val model: MaiaModel
) {

    companion object {
        @Volatile private var INSTANCE: MaiaEngine? = null
        private val lock = ReentrantLock()

        fun getInstance(context: Context, model: MaiaModel = MaiaModel.MAIA_1500): MaiaEngine {
            var instance = INSTANCE
            if (instance == null || instance.model != model) {
                lock.lock()
                try {
                    instance = INSTANCE
                    if (instance == null || instance.model != model) {
                        instance = MaiaEngine(context.applicationContext, model)
                        INSTANCE = instance
                    }
                } finally {
                    lock.unlock()
                }
            }
            return instance!!
        }

        fun reset() {
            lock.lock()
            try {
                INSTANCE?.close()
                INSTANCE = null
            } finally {
                lock.unlock()
            }
        }
    }

    private var interpreter: Interpreter? = null
    private var gpuDelegate: Any? = null
    private val inputShape = intArrayOf(1, 64, 96)
    private val outputPolicyShape = intArrayOf(1, 4672)
    private val outputValueShape = intArrayOf(1, 3)
    private val inputBuffer = ByteBuffer.allocateDirect(1 * 64 * 96 * 4).order(ByteOrder.nativeOrder())
    private val policyOutput = Array(1) { FloatArray(4672) }
    private val valueOutput = Array(1) { FloatArray(3) }

    init {
        initInterpreter()
    }

    private fun initInterpreter() {
        val options = Interpreter.Options().apply {
            setNumThreads(4)
            val compatList = CompatibilityList()
            if (compatList.isDelegateSupportedOnThisDevice) {
                val factory = GpuDelegateFactory()
                gpuDelegate = factory.createDelegate(GpuDelegateFactory.Options().apply {
                    setInferencePreference(GpuDelegateFactory.Options.INFERENCE_PREFERENCE_FAST_SINGLE_ANSWER)
                    setInferencePriority1(GpuDelegateFactory.Options.INFERENCE_PRIORITY_MIN_LATENCY)
                })
                if (gpuDelegate != null) {
                    addDelegate(gpuDelegate)
                    Log.d("MaiaEngine", "GPU delegate enabled")
                }
            } else {
                Log.d("MaiaEngine", "GPU delegate not supported, using CPU")
            }
        }

        try {
            val modelFile = copyModelToFile(model.assetName)
            if (modelFile.length() > 0) {
                interpreter = Interpreter(modelFile, options)
                Log.d("MaiaEngine", "Loaded model: ${model.assetName}")
            } else {
                Log.w("MaiaEngine", "Model file is empty (placeholder): ${model.assetName}. Maia predictions disabled.")
            }
        } catch (e: Exception) {
            Log.e("MaiaEngine", "Failed to load model", e)
            // Don't crash - just disable Maia
            interpreter = null
        }
    }

    private fun copyModelToFile(assetName: String): java.io.File {
        val cacheFile = java.io.File(context.cacheDir, assetName)
        if (cacheFile.exists() && cacheFile.length() > 0) return cacheFile

        try {
            context.assets.open(assetName).use { input ->
                java.io.FileOutputStream(cacheFile).use { output ->
                    input.copyTo(output)
                }
            }
        } catch (e: Exception) {
            Log.w("MaiaEngine", "Could not copy model asset: $assetName", e)
        }
        return cacheFile
    }

    fun predict(fen: String, legalMoves: List<String>): List<MaiaPrediction> {
        if (interpreter == null) {
            Log.w("MaiaEngine", "Interpreter not initialized (missing model), returning empty predictions")
            return emptyList()
        }
        return try {
            buildInputTensor(fen)
            runInference()
            parseOutput(legalMoves)
        } catch (e: Exception) {
            Log.e("MaiaEngine", "Prediction failed", e)
            emptyList()
        }
    }

    private fun buildInputTensor(fen: String) {
        val tokens = fenToTokens(fen)
        inputBuffer.rewind()
        val floatBuffer = inputBuffer.asFloatBuffer()
        tokens.forEach { floatBuffer.put(it) }
    }

    private fun fenToTokens(fen: String): FloatArray {
        val tokens = FloatArray(64 * 96)
        val parts = fen.split(" ")
        val boardFen = parts[0]
        val sideToMove = if (parts.size > 1) parts[1] else "w"
        val castling = if (parts.size > 2) parts[2] else "-"
        val epSquare = if (parts.size > 3) parts[3] else "-"

        // Piece planes (12 piece types × 64 squares = 768)
        val pieceMap = mapOf(
            'P' to 0, 'N' to 1, 'B' to 2, 'R' to 3, 'Q' to 4, 'K' to 5,
            'p' to 6, 'n' to 7, 'b' to 8, 'r' to 9, 'q' to 10, 'k' to 11
        )

        var sq = 0
        for (c in boardFen) {
            when (c) {
                '/' -> continue
                in '1'..'8' -> sq += c - '0'
                else -> {
                    val pieceIdx = pieceMap[c] ?: continue
                    tokens[pieceIdx * 64 + sq] = 1f
                    sq++
                }
            }
        }

        // Side to move (plane 12)
        if (sideToMove == "w") {
            for (i in 0..63) tokens[12 * 64 + i] = 1f
        }

        // Castling rights (planes 13-16)
        for (c in castling) {
            when (c) {
                'K' -> for (i in 0..63) tokens[13 * 64 + i] = 1f
                'Q' -> for (i in 0..63) tokens[14 * 64 + i] = 1f
                'k' -> for (i in 0..63) tokens[15 * 64 + i] = 1f
                'q' -> for (i in 0..63) tokens[16 * 64 + i] = 1f
            }
        }

        // En passant square (plane 17)
        if (epSquare != "-") {
            val file = epSquare[0] - 'a'
            val rank = epSquare[1] - '1'
            val epsq = rank * 8 + file
            tokens[17 * 64 + epsq] = 1f
        }

        // Halfmove clock (plane 18) - normalized
        val halfmove = if (parts.size > 4) parts[4].toIntOrNull() ?: 0 else 0
        for (i in 0..63) tokens[18 * 64 + i] = (halfmove / 100f).coerceIn(0f, 1f)

        // Fullmove number (plane 19) - normalized
        val fullmove = if (parts.size > 5) parts[5].toIntOrNull() ?: 1 else 1
        for (i in 0..63) tokens[19 * 64 + i] = (fullmove / 200f).coerceIn(0f, 1f)

        // Repetition planes (20-23) - simplified, all zeros for now
        // The remaining 76 planes (24-99) are typically for history/attack tables
        // Maia 3 uses 96 planes total, we fill what we can

        return tokens
    }

    private fun runInference() {
        interpreter?.runForMultipleInputsOutputs(
            arrayOf(inputBuffer),
            mapOf(0 to policyOutput, 1 to valueOutput)
        )
    }

    private fun parseOutput(legalMoves: List<String>): List<MaiaPrediction> {
        val moveToIndex = buildMoveToIndex()
        val predictions = mutableListOf<MaiaPrediction>()

        // Softmax policy
        val policyLogits = policyOutput[0]
        val maxLogit = policyLogits.maxOrNull() ?: 0f
        var sumExp = 0f
        for (i in policyLogits.indices) {
            sumExp += kotlin.math.exp(policyLogits[i] - maxLogit)
        }
        val policyProbs = FloatArray(policyLogits.size)
        for (i in policyLogits.indices) {
            policyProbs[i] = kotlin.math.exp(policyLogits[i] - maxLogit) / sumExp
        }

        // Value head (win/draw/loss)
        val valueLogits = valueOutput[0]
        val maxValue = valueLogits.maxOrNull() ?: 0f
        var sumValueExp = 0f
        for (v in valueLogits) sumValueExp += kotlin.math.exp(v - maxValue)
        val winProb = kotlin.math.exp(valueLogits[0] - maxValue) / sumValueExp
        val drawProb = kotlin.math.exp(valueLogits[1] - maxValue) / sumValueExp
        val lossProb = kotlin.math.exp(valueLogits[2] - maxValue) / sumValueExp

        for (move in legalMoves) {
            val idx = moveToIndex[move] ?: continue
            val prob = policyProbs[idx]
            if (prob > 0.0001f) {
                predictions.add(MaiaPrediction(
                    move = move,
                    policyProb = prob,
                    winProb = winProb,
                    drawProb = drawProb,
                    lossProb = lossProb
                ))
            }
        }

        return predictions.sortedByDescending { it.policyProb }
    }

    private fun buildMoveToIndex(): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        var idx = 0

        // Generate all possible UCI moves (4672 total for chess)
        for (fromRank in 0..7) {
            for (fromFile in 0..7) {
                val from = fromRank * 8 + fromFile

                // Queen moves (sliding)
                for (dr in -7..7) {
                    for (df in -7..7) {
                        if (dr == 0 && df == 0) continue
                        if (Math.abs(dr) != Math.abs(df) && dr != 0 && df != 0) continue
                        val toRank = fromRank + dr
                        val toFile = fromFile + df
                        if (toRank !in 0..7 || toFile !in 0..7) continue
                        val to = toRank * 8 + toFile
                        map[moveToUci(from, to, ' ')] = idx++
                    }
                }

                // Knight moves
                val knightMoves = intArrayOf(-17, -15, -10, -6, 6, 10, 15, 17)
                for (delta in knightMoves) {
                    val to = from + delta
                    if (to !in 0..63) continue
                    val fromFileMod = from % 8
                    val toFileMod = to % 8
                    if (Math.abs(fromFileMod - toFileMod) > 2) continue
                    map[moveToUci(from, to, ' ')] = idx++
                }

                // Promotions
                if (fromRank == 6 || fromRank == 1) {
                    val promotionPieces = charArrayOf('q', 'r', 'b', 'n')
                    for (df in -1..1) {
                        val toFile = fromFile + df
                        if (toFile !in 0..7) continue
                        val toRank = if (fromRank == 6) 7 else 0
                        val to = toRank * 8 + toFile
                        for (promo in promotionPieces) {
                            map[moveToUci(from, to, promo)] = idx++
                        }
                    }
                }
            }
        }

        return map
    }

    private fun moveToUci(from: Int, to: Int, promotion: Char): String {
        val fromFile = 'a' + (from % 8)
        val fromRank = '1' + (from / 8)
        val toFile = 'a' + (to % 8)
        val toRank = '1' + (to / 8)
        return "$fromFile$fromRank$toFile$toRank${if (promotion != ' ') promotion else ""}"
    }

    fun close() {
        interpreter?.close()
        interpreter = null
        gpuDelegate = null
    }

    // Synchronous wrapper for coroutine use
    suspend fun predictAsync(fen: String, legalMoves: List<String>): List<MaiaPrediction> = withContext(Dispatchers.IO) {
        predict(fen, legalMoves)
    }
}