package com.voiceai.assistant

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
    private lateinit var etApiKey: EditText
    private lateinit var etWakeWord: EditText
    private lateinit var btnToggleBackground: Button

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tts: TextToSpeech? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true
        if (!micGranted) {
            Toast.makeText(this, "Microphone permission zaroori hai.", Toast.LENGTH_LONG).show()
        }
    }

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                processManualCommand(spoken)
            }
        }
    }

    private val logReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val text = intent?.getStringExtra(VoiceListenerService.EXTRA_TEXT) ?: return
            appendLog(text)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        tvLog = findViewById(R.id.tvLog)
        etApiKey = findViewById(R.id.etApiKey)
        etWakeWord = findViewById(R.id.etWakeWord)
        btnToggleBackground = findViewById(R.id.btnToggleBackground)

        val btnSaveSettings = findViewById<Button>(R.id.btnSaveSettings)
        val btnSpeakNow = findViewById<Button>(R.id.btnSpeakNow)

        tts = TextToSpeech(this, this)

        val prefs = getSharedPreferences("voice_ai_prefs", MODE_PRIVATE)
        etApiKey.setText(prefs.getString("api_key", ""))
        etWakeWord.setText(prefs.getString("wake_word", "jarvis"))

        btnSaveSettings.setOnClickListener {
            prefs.edit()
                .putString("api_key", etApiKey.text.toString().trim())
                .putString("wake_word", etWakeWord.text.toString().trim().ifEmpty { "jarvis" })
                .apply()
            Toast.makeText(this, "Settings saved!", Toast.LENGTH_SHORT).show()
        }

        btnSpeakNow.setOnClickListener {
            launchVoicePrompt()
        }

        btnToggleBackground.setOnClickListener {
            toggleBackgroundService()
        }

        requestNeededPermissions()
        updateServiceButton()

        if (intent?.action == Intent.ACTION_ASSIST || intent?.action == Intent.ACTION_VOICE_COMMAND) {
            launchVoicePrompt()
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(VoiceListenerService.ACTION_LOG)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(logReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(logReceiver, filter)
        }
        updateServiceButton()
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(logReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        tts?.shutdown()
        uiScope.cancel()
        super.onDestroy()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("hi", "IN")
        }
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun launchVoicePrompt() {
        val offline = !OfflineCommandParser.isInternetAvailable(this)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, if (offline) "Offline command boliye..." else "Apna command boliye...")
            if (offline) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }
        try {
            speechLauncher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Voice input available nahi hai.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun processManualCommand(spoken: String) {
        val apiKey = getSharedPreferences("voice_ai_prefs", MODE_PRIVATE)
            .getString("api_key", "")?.trim().orEmpty()
        tvStatus.text = "Status: Processing..."
        appendLog("You: $spoken")

        uiScope.launch {
            val offlineCmd = OfflineCommandParser.parse(this@MainActivity, spoken)
            val cmd = when {
                offlineCmd != null -> offlineCmd
                OfflineCommandParser.isInternetAvailable(this@MainActivity) ->
                    GeminiClient.askGemini(apiKey, spoken)
                else -> AssistantCommand(
                    action = "chat",
                    target = "",
                    message = "",
                    reply = "Internet band hai. Abhi Torch, Time, Battery, Alarm, Call ya App open bol sakte hain."
                )
            }

            val resultText = ActionExecutor.execute(this@MainActivity, cmd)
            val reply = cmd.reply.ifBlank { resultText }
            val tag = if (offlineCmd != null) "[Offline]" else "[AI]"
            tvStatus.text = if (offlineCmd != null) "Status: Offline Command Done" else "Status: Ready (Hybrid)"
            appendLog("$tag $reply")
            tts?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "manual_reply")
        }
    }

    private fun toggleBackgroundService() {
        val serviceIntent = Intent(this, VoiceListenerService::class.java)
        if (VoiceListenerService.isRunning) {
            stopService(serviceIntent)
            tvStatus.text = "Status: Background stopped"
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            tvStatus.text = "Status: Always-On Listening Active"
        }
        btnToggleBackground.postDelayed({ updateServiceButton() }, 300)
    }

    private fun updateServiceButton() {
        btnToggleBackground.text = if (VoiceListenerService.isRunning) {
            "Stop Background Listening"
        } else {
            "Start Always-On Background Listening"
        }
    }

    private fun appendLog(line: String) {
        val current = tvLog.text.toString()
        tvLog.text = "$line\n$current"
    }
}
