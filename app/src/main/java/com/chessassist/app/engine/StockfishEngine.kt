package com.chessassist.app.engine

import android.util.Log
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

interface EngineCallback {
    fun onBestMove(move: String, ponder: String)
    fun onInfo(
        depth: Int,
        seldepth: Int,
        scoreCp: Int,
        scoreMate: Int,
        nodes: Long,
        nps: Long,
        tbhits: Long,
        timeMs: Int,
        pv: String,
        multipv: Int
    )
}

class StockfishEngine private constructor() {

    companion object {
        @Volatile private var INSTANCE: StockfishEngine? = null
        fun getInstance(): StockfishEngine = INSTANCE ?: synchronized(this) {
            INSTANCE ?: StockfishEngine().also { INSTANCE = it }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val callbackRef = AtomicReference<EngineCallback?>(null)
    private val isRunning = AtomicBoolean(false)
    private val currentJob = AtomicReference<Job?>(null)

    init {
        System.loadLibrary("chessassist_jni")
    }

    private external fun nativeStartEngine(callback: EngineCallback)
    private external fun nativeStopEngine()
    private external fun nativeSetPosition(fen: String)
    private external fun nativeGo(depth: Int, elo: Int, multipv: Int)
    private external fun nativeStopSearch()
    private external fun nativeGetLegalMoves(fen: String): String
    private external fun nativeGetBestMove(): String
    private external fun nativeGetPonderMove(): String
    private external fun nativeIsEngineRunning(): Boolean
    private external fun nativeSetTTSize(sizeMb: Int)
    private external fun nativeSetThreads(threads: Int)
    private external fun nativeSetSyzygyPath(path: String)

    fun initialize(callback: EngineCallback) {
        if (isRunning.getAndSet(true)) return
        callbackRef.set(callback)
        scope.launch { nativeStartEngine(callback) }
    }

    fun shutdown() {
        if (!isRunning.getAndSet(false)) return
        currentJob.getAndSet(null)?.cancel()
        scope.launch { nativeStopEngine() }
        callbackRef.set(null)
    }

    fun setPosition(fen: String) {
        scope.launch { nativeSetPosition(fen) }
    }

    fun go(depth: Int = 20, elo: Int = 0, multipv: Int = 1) {
        stopSearch()
        val job = scope.launch { nativeGo(depth, elo, multipv) }
        currentJob.set(job)
    }

    fun stopSearch() {
        currentJob.getAndSet(null)?.cancel()
        scope.launch { nativeStopSearch() }
    }

    suspend fun getLegalMoves(fen: String): List<String> = withContext(Dispatchers.IO) {
        val result = nativeGetLegalMoves(fen)
        if (result.isEmpty()) emptyList() else result.split(",")
    }

    suspend fun getBestMove(): String = withContext(Dispatchers.IO) {
        nativeGetBestMove()
    }

    suspend fun getPonderMove(): String = withContext(Dispatchers.IO) {
        nativeGetPonderMove()
    }

    fun isEngineRunning(): Boolean = nativeIsEngineRunning()

    fun setTranspositionTableSize(sizeMb: Int) {
        scope.launch { nativeSetTTSize(sizeMb) }
    }

    fun setThreadCount(threads: Int) {
        scope.launch { nativeSetThreads(threads) }
    }

    fun setSyzygyPath(path: String) {
        scope.launch { nativeSetSyzygyPath(path) }
    }
}