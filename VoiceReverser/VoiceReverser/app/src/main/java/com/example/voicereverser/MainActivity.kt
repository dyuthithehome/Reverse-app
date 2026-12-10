package com.example.voicereverser

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Button
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var btnRecord: Button
    private lateinit var btnPlay: Button
    private lateinit var btnReverse: Button
    private lateinit var btnHistory: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvTimer: TextView

    private var recorder: Recorder? = null
    private var recordingFile: java.io.File? = null
    private var startTime = 0L
    private var playMode = 0 // 0 = idle, 1 = original, 2 = reversed
    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            val s = (SystemClock.elapsedRealtime() - startTime) / 1000
            tvTimer.text = "%02d:%02d".format(s / 60, s % 60)
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        btnRecord = findViewById(R.id.btnRecord)
        btnPlay = findViewById(R.id.btnPlay)
        btnReverse = findViewById(R.id.btnReverse)
        btnHistory = findViewById(R.id.btnHistory)
        tvStatus = findViewById(R.id.tvStatus)
        tvTimer = findViewById(R.id.tvTimer)

        btnRecord.setOnClickListener { toggleRecord() }
        btnPlay.setOnClickListener { togglePlay(1) }
        btnReverse.setOnClickListener { togglePlay(2) }
        btnHistory.setOnClickListener {
            stopPlayback()
            startActivity(Intent(this, HistoryActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    override fun onPause() {
        super.onPause()
        stopPlayback()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (recorder != null) stopRecording()
    }

    // ---------- recording ----------
    private fun toggleRecord() {
        if (recorder != null) { stopRecording(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        startRecording()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) startRecording()
        else Toast.makeText(this, "Microphone permission is needed to record", Toast.LENGTH_LONG).show()
    }

    private fun startRecording() {
        stopPlayback()
        val f = Storage.newFile(this)
        recordingFile = f
        recorder = Recorder(f).also { it.start() }
        startTime = SystemClock.elapsedRealtime()
        handler.post(ticker)
        refreshUi()
    }

    private fun stopRecording() {
        handler.removeCallbacks(ticker)
        recorder?.stop()
        recorder = null
        recordingFile?.let { Storage.setSelected(this, it) }
        refreshUi()
    }

    // ---------- playback ----------
    private fun togglePlay(mode: Int) {
        if (recorder != null) return
        if (playMode == mode) { stopPlayback(); return }
        val f = Storage.current(this)
        if (f == null) {
            Toast.makeText(this, "Record something first", Toast.LENGTH_SHORT).show()
            return
        }
        playMode = mode
        refreshUi()
        Player.play(f, reverse = mode == 2) {
            runOnUiThread { playMode = 0; refreshUi() }
        }
    }

    private fun stopPlayback() {
        Player.stop()
        playMode = 0
        refreshUi()
    }

    // ---------- UI ----------
    private fun refreshUi() {
        val recording = recorder != null
        btnRecord.text = if (recording) "■  STOP RECORDING" else "●  RECORD"
        btnPlay.text = if (playMode == 1) "■  STOP" else "▶  PLAY ORIGINAL"
        btnReverse.text = if (playMode == 2) "■  STOP" else "⏪  PLAY REVERSED"
        btnPlay.isEnabled = !recording
        btnReverse.isEnabled = !recording
        btnPlay.alpha = if (recording) 0.4f else 1f
        btnReverse.alpha = if (recording) 0.4f else 1f
        tvTimer.text = if (recording) tvTimer.text else "00:00"
        tvStatus.text = when {
            recording -> "Recording…"
            playMode == 1 -> "Playing original"
            playMode == 2 -> "Playing in reverse"
            else -> Storage.current(this)?.let { "Selected: ${it.nameWithoutExtension}" }
                ?: "No recordings yet"
        }
    }
}
