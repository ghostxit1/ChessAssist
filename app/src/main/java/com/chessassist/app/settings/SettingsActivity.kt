package com.chessassist.app.settings

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.chessassist.app.R
import com.chessassist.app.databinding.ActivitySettingsBinding
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var settingsManager: SettingsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        settingsManager = SettingsManager.getInstance(this)

        setupToolbar()
        setupEngineSettings()
        setupMaiaSettings()
        setupOverlaySettings()
        setupAutoPlaySettings()
        setupActions()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupEngineSettings() {
        // Engine Depth
        settingsManager.engineDepth.collectIn(lifecycleScope) { depth ->
            binding.engineDepthSeekBar.progress = depth - 1
            binding.engineDepthValue.text = depth.toString()
        }
        binding.engineDepthSeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val depth = progress + 1
                    binding.engineDepthValue.text = depth.toString()
                }
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                val depth = seekBar.progress + 1
                lifecycleScope.launch { settingsManager.setEngineDepth(depth) }
            }
        })

        // Engine ELO
        settingsManager.engineElo.collectIn(lifecycleScope) { elo ->
            binding.engineEloSeekBar.progress = elo / 50
            binding.engineEloValue.text = if (elo == 0) "Unlimited" else elo.toString()
        }
        binding.engineEloSeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val elo = progress * 50
                    binding.engineEloValue.text = if (elo == 0) "Unlimited" else elo.toString()
                }
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                val elo = seekBar.progress * 50
                lifecycleScope.launch { settingsManager.setEngineElo(elo) }
            }
        })

        // Threads
        settingsManager.engineThreads.collectIn(lifecycleScope) { threads ->
            binding.engineThreadsSeekBar.progress = threads - 1
            binding.engineThreadsValue.text = threads.toString()
        }
        binding.engineThreadsSeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) binding.engineThreadsValue.text = (progress + 1).toString()
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                lifecycleScope.launch { settingsManager.setEngineThreads(seekBar.progress + 1) }
            }
        })

        // TT Size
        settingsManager.ttSize.collectIn(lifecycleScope) { size ->
            binding.ttSizeSeekBar.progress = (size / 16) - 1
            binding.ttSizeValue.text = "${size} MB"
        }
        binding.ttSizeSeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) binding.ttSizeValue.text = "${(progress + 1) * 16} MB"
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                lifecycleScope.launch { settingsManager.setTTSize((seekBar.progress + 1) * 16) }
            }
        })

        // MultiPV
        settingsManager.multipv.collectIn(lifecycleScope) { mpv ->
            binding.multipvSeekBar.progress = mpv - 1
            binding.multipvValue.text = mpv.toString()
        }
        binding.multipvSeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) binding.multipvValue.text = (progress + 1).toString()
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                lifecycleScope.launch { settingsManager.setMultiPV(seekBar.progress + 1) }
            }
        })
    }

    private fun setupMaiaSettings() {
        val models = arrayOf("MAIA_1100", "MAIA_1500", "MAIA_1900")
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, models)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.maiaModelSpinner.adapter = adapter

        settingsManager.maiaModel.collectIn(lifecycleScope) { model ->
            val index = models.indexOf(model)
            if (index >= 0) binding.maiaModelSpinner.setSelection(index)
        }

        binding.maiaModelSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                lifecycleScope.launch { settingsManager.setMaiaModel(models[position]) }
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        settingsManager.showMaiaArrows.collectIn(lifecycleScope) { show ->
            binding.showMaiaArrowsSwitch.isChecked = show
        }
        binding.showMaiaArrowsSwitch.setOnCheckedChangeListener { _, isChecked ->
            lifecycleScope.launch { settingsManager.setShowMaiaArrows(isChecked) }
        }
    }

    private fun setupOverlaySettings() {
        settingsManager.showEvalBar.collectIn(lifecycleScope) { show ->
            binding.showEvalBarSwitch.isChecked = show
        }
        binding.showEvalBarSwitch.setOnCheckedChangeListener { _, isChecked ->
            lifecycleScope.launch { settingsManager.setShowEvalBar(isChecked) }
        }

        settingsManager.showWinPercent.collectIn(lifecycleScope) { show ->
            binding.showWinPercentSwitch.isChecked = show
        }
        binding.showWinPercentSwitch.setOnCheckedChangeListener { _, isChecked ->
            lifecycleScope.launch { settingsManager.setShowWinPercent(isChecked) }
        }

        settingsManager.arrowThickness.collectIn(lifecycleScope) { thickness ->
            binding.arrowThicknessSeekBar.progress = (thickness * 2).toInt() - 4
            binding.arrowThicknessValue.text = String.format("%.1f", thickness)
        }
        binding.arrowThicknessSeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) binding.arrowThicknessValue.text = String.format("%.1f", (progress + 4) / 2f)
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                val thickness = (seekBar.progress + 4) / 2f
                lifecycleScope.launch { settingsManager.setArrowThickness(thickness) }
            }
        })

        settingsManager.evalBarWidth.collectIn(lifecycleScope) { width ->
            binding.evalBarWidthSeekBar.progress = width.toInt() - 12
            binding.evalBarWidthValue.text = "${width.toInt()} dp"
        }
        binding.evalBarWidthSeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) binding.evalBarWidthValue.text = "${progress + 12} dp"
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                lifecycleScope.launch { settingsManager.setEvalBarWidth((seekBar.progress + 12).toFloat()) }
            }
        })
    }

    private fun setupAutoPlaySettings() {
        settingsManager.autoPlayEnabled.collectIn(lifecycleScope) { enabled ->
            binding.autoPlaySwitch.isChecked = enabled
            binding.autoPlaySettingsGroup.isEnabled = enabled
        }
        binding.autoPlaySwitch.setOnCheckedChangeListener { _, isChecked ->
            lifecycleScope.launch { settingsManager.setAutoPlayEnabled(isChecked) }
        }

        settingsManager.minMoveDelay.collectIn(lifecycleScope) { delay ->
            binding.minDelaySeekBar.progress = (delay - 100) / 50
            binding.minDelayValue.text = "${delay} ms"
        }
        binding.minDelaySeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) binding.minDelayValue.text = "${progress * 50 + 100} ms"
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                lifecycleScope.launch { settingsManager.setMinMoveDelay(seekBar.progress * 50 + 100) }
            }
        })

        settingsManager.maxMoveDelay.collectIn(lifecycleScope) { delay ->
            binding.maxDelaySeekBar.progress = (delay - 500) / 100
            binding.maxDelayValue.text = "${delay} ms"
        }
        binding.maxDelaySeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) binding.maxDelayValue.text = "${progress * 100 + 500} ms"
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                lifecycleScope.launch { settingsManager.setMaxMoveDelay(seekBar.progress * 100 + 500) }
            }
        })

        settingsManager.jitterMs.collectIn(lifecycleScope) { jitter ->
            binding.jitterSeekBar.progress = jitter / 50
            binding.jitterValue.text = "${jitter} ms"
        }
        binding.jitterSeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) binding.jitterValue.text = "${progress * 50} ms"
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                lifecycleScope.launch { settingsManager.setJitterMs(seekBar.progress * 50) }
            }
        })

        settingsManager.secondBestProb.collectIn(lifecycleScope) { prob ->
            binding.secondBestSeekBar.progress = (prob * 100).toInt()
            binding.secondBestValue.text = String.format("%.0f%%", prob * 100)
        }
        binding.secondBestSeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) binding.secondBestValue.text = "${progress}%"
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                lifecycleScope.launch { settingsManager.setSecondBestProb(seekBar.progress / 100f) }
            }
        })

        settingsManager.maiaProb.collectIn(lifecycleScope) { prob ->
            binding.maiaProbSeekBar.progress = (prob * 100).toInt()
            binding.maiaProbValue.text = String.format("%.0f%%", prob * 100)
        }
        binding.maiaProbSeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) binding.maiaProbValue.text = "${progress}%"
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                lifecycleScope.launch { settingsManager.setMaiaProb(seekBar.progress / 100f) }
            }
        })
    }

    private fun setupActions() {
        binding.btnTestOverlay.setOnClickListener {
            // Start overlay service for testing
            val intent = android.content.Intent(this, com.chessassist.app.overlay.OverlayService::class.java)
            startService(intent)
        }

        binding.btnStopOverlay.setOnClickListener {
            val intent = android.content.Intent(this, com.chessassist.app.overlay.OverlayService::class.java)
            stopService(intent)
        }

        binding.btnOpenAccessibility.setOnClickListener {
            val intent = android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
            startActivity(intent)
        }
    }
}