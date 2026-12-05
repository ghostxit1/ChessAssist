package com.chessassist.app.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.dataStore by preferencesDataStore(name = "chessassist_settings")

class SettingsManager private constructor(private val context: Context) {

    companion object {
        @Volatile private var INSTANCE: SettingsManager? = null
        fun getInstance(context: Context): SettingsManager =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: SettingsManager(context.applicationContext).also { INSTANCE = it }
            }
    }

    private val dataStore = context.dataStore
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // Keys
    private val KEY_ENGINE_DEPTH = intPreferencesKey("engine_depth")
    private val KEY_ENGINE_ELO = intPreferencesKey("engine_elo")
    private val KEY_ENGINE_THREADS = intPreferencesKey("engine_threads")
    private val KEY_TT_SIZE = intPreferencesKey("tt_size_mb")
    private val KEY_MULTIPV = intPreferencesKey("multipv")
    private val KEY_MAIA_MODEL = stringPreferencesKey("maia_model")
    private val KEY_SHOW_EVAL_BAR = booleanPreferencesKey("show_eval_bar")
    private val KEY_SHOW_WIN_PERCENT = booleanPreferencesKey("show_win_percent")
    private val KEY_SHOW_MAIA_ARROWS = booleanPreferencesKey("show_maia_arrows")
    private val KEY_ARROW_THICKNESS = floatPreferencesKey("arrow_thickness")
    private val KEY_EVAL_BAR_WIDTH = floatPreferencesKey("eval_bar_width")
    private val KEY_AUTO_PLAY_ENABLED = booleanPreferencesKey("auto_play_enabled")
    private val KEY_MIN_MOVE_DELAY = intPreferencesKey("min_move_delay")
    private val KEY_MAX_MOVE_DELAY = intPreferencesKey("max_move_delay")
    private val KEY_JITTER = intPreferencesKey("jitter_ms")
    private val KEY_SECOND_BEST_PROB = floatPreferencesKey("second_best_prob")
    private val KEY_MAIA_PROB = floatPreferencesKey("maia_prob")
    private val KEY_OVERLAY_X = intPreferencesKey("overlay_x")
    private val KEY_OVERLAY_Y = intPreferencesKey("overlay_y")
    private val KEY_OVERLAY_WIDTH = intPreferencesKey("overlay_width")
    private val KEY_OVERLAY_HEIGHT = intPreferencesKey("overlay_height")

    // State flows for UI observation
    private val _engineDepth = MutableStateFlow(20)
    val engineDepth = _engineDepth.asStateFlow()

    private val _engineElo = MutableStateFlow(0)
    val engineElo = _engineElo.asStateFlow()

    private val _engineThreads = MutableStateFlow(2)
    val engineThreads = _engineThreads.asStateFlow()

    private val _ttSize = MutableStateFlow(64)
    val ttSize = _ttSize.asStateFlow()

    private val _multipv = MutableStateFlow(3)
    val multipv = _multipv.asStateFlow()

    private val _maiaModel = MutableStateFlow("MAIA_1500")
    val maiaModel = _maiaModel.asStateFlow()

    private val _showEvalBar = MutableStateFlow(true)
    val showEvalBar = _showEvalBar.asStateFlow()

    private val _showWinPercent = MutableStateFlow(true)
    val showWinPercent = _showWinPercent.asStateFlow()

    private val _showMaiaArrows = MutableStateFlow(false)
    val showMaiaArrows = _showMaiaArrows.asStateFlow()

    private val _arrowThickness = MutableStateFlow(8f)
    val arrowThickness = _arrowThickness.asStateFlow()

    private val _evalBarWidth = MutableStateFlow(24f)
    val evalBarWidth = _evalBarWidth.asStateFlow()

    private val _autoPlayEnabled = MutableStateFlow(false)
    val autoPlayEnabled = _autoPlayEnabled.asStateFlow()

    private val _minMoveDelay = MutableStateFlow(500)
    val minMoveDelay = _minMoveDelay.asStateFlow()

    private val _maxMoveDelay = MutableStateFlow(2000)
    val maxMoveDelay = _maxMoveDelay.asStateFlow()

    private val _jitterMs = MutableStateFlow(300)
    val jitterMs = _jitterMs.asStateFlow()

    private val _secondBestProb = MutableStateFlow(0.1f)
    val secondBestProb = _secondBestProb.asStateFlow()

    private val _maiaProb = MutableStateFlow(0.2f)
    val maiaProb = _maiaProb.asStateFlow()

    init {
        loadAllSettings()
    }

    private fun loadAllSettings() {
        scope.launch {
            val prefs = dataStore.data.first()
            _engineDepth.value = prefs[KEY_ENGINE_DEPTH] ?: 20
            _engineElo.value = prefs[KEY_ENGINE_ELO] ?: 0
            _engineThreads.value = prefs[KEY_ENGINE_THREADS] ?: 2
            _ttSize.value = prefs[KEY_TT_SIZE] ?: 64
            _multipv.value = prefs[KEY_MULTIPV] ?: 3
            _maiaModel.value = prefs[KEY_MAIA_MODEL] ?: "MAIA_1500"
            _showEvalBar.value = prefs[KEY_SHOW_EVAL_BAR] ?: true
            _showWinPercent.value = prefs[KEY_SHOW_WIN_PERCENT] ?: true
            _showMaiaArrows.value = prefs[KEY_SHOW_MAIA_ARROWS] ?: false
            _arrowThickness.value = prefs[KEY_ARROW_THICKNESS] ?: 8f
            _evalBarWidth.value = prefs[KEY_EVAL_BAR_WIDTH] ?: 24f
            _autoPlayEnabled.value = prefs[KEY_AUTO_PLAY_ENABLED] ?: false
            _minMoveDelay.value = prefs[KEY_MIN_MOVE_DELAY] ?: 500
            _maxMoveDelay.value = prefs[KEY_MAX_MOVE_DELAY] ?: 2000
            _jitterMs.value = prefs[KEY_JITTER] ?: 300
            _secondBestProb.value = prefs[KEY_SECOND_BEST_PROB] ?: 0.1f
            _maiaProb.value = prefs[KEY_MAIA_PROB] ?: 0.2f
        }
    }

    suspend fun setEngineDepth(value: Int) {
        _engineDepth.value = value
        dataStore.edit { it[KEY_ENGINE_DEPTH] = value }
    }

    suspend fun setEngineElo(value: Int) {
        _engineElo.value = value
        dataStore.edit { it[KEY_ENGINE_ELO] = value }
    }

    suspend fun setEngineThreads(value: Int) {
        _engineThreads.value = value
        dataStore.edit { it[KEY_ENGINE_THREADS] = value }
    }

    suspend fun setTTSize(value: Int) {
        _ttSize.value = value
        dataStore.edit { it[KEY_TT_SIZE] = value }
    }

    suspend fun setMultiPV(value: Int) {
        _multipv.value = value
        dataStore.edit { it[KEY_MULTIPV] = value }
    }

    suspend fun setMaiaModel(value: String) {
        _maiaModel.value = value
        dataStore.edit { it[KEY_MAIA_MODEL] = value }
    }

    suspend fun setShowEvalBar(value: Boolean) {
        _showEvalBar.value = value
        dataStore.edit { it[KEY_SHOW_EVAL_BAR] = value }
    }

    suspend fun setShowWinPercent(value: Boolean) {
        _showWinPercent.value = value
        dataStore.edit { it[KEY_SHOW_WIN_PERCENT] = value }
    }

    suspend fun setShowMaiaArrows(value: Boolean) {
        _showMaiaArrows.value = value
        dataStore.edit { it[KEY_SHOW_MAIA_ARROWS] = value }
    }

    suspend fun setArrowThickness(value: Float) {
        _arrowThickness.value = value
        dataStore.edit { it[KEY_ARROW_THICKNESS] = value }
    }

    suspend fun setEvalBarWidth(value: Float) {
        _evalBarWidth.value = value
        dataStore.edit { it[KEY_EVAL_BAR_WIDTH] = value }
    }

    suspend fun setAutoPlayEnabled(value: Boolean) {
        _autoPlayEnabled.value = value
        dataStore.edit { it[KEY_AUTO_PLAY_ENABLED] = value }
    }

    suspend fun setMinMoveDelay(value: Int) {
        _minMoveDelay.value = value
        dataStore.edit { it[KEY_MIN_MOVE_DELAY] = value }
    }

    suspend fun setMaxMoveDelay(value: Int) {
        _maxMoveDelay.value = value
        dataStore.edit { it[KEY_MAX_MOVE_DELAY] = value }
    }

    suspend fun setJitterMs(value: Int) {
        _jitterMs.value = value
        dataStore.edit { it[KEY_JITTER] = value }
    }

    suspend fun setSecondBestProb(value: Float) {
        _secondBestProb.value = value
        dataStore.edit { it[KEY_SECOND_BEST_PROB] = value }
    }

    suspend fun setMaiaProb(value: Float) {
        _maiaProb.value = value
        dataStore.edit { it[KEY_MAIA_PROB] = value }
    }

    suspend fun setOverlayPosition(x: Int, y: Int, width: Int, height: Int) {
        dataStore.edit {
            it[KEY_OVERLAY_X] = x
            it[KEY_OVERLAY_Y] = y
            it[KEY_OVERLAY_WIDTH] = width
            it[KEY_OVERLAY_HEIGHT] = height
        }
    }
}