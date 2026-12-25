package com.voiceai.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class VoiceListenerService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val CHANNEL_ID = "voice_ai_listener_channel"
        const val NOTIF_ID = 1001
        const val ACTION_LOG = "com.voiceai.assistant.LOG"
        const val EXTRA_TEXT = "text"
        @Volatile
        var isRunning: Boolean = false
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isProcessing = false

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification("Listening (Offline + Online Hybrid)..."))
        tts = TextToSpeech(this, this)
        initRecognizer()
        startListeningLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        mainHandler.removeCallbacksAndMessages(null)
        speechRecognizer?.destroy()
        tts?.shutdown()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("hi", "IN")
        }
    }

    private fun initRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            emitLog("Speech recognition is device par available nahi hai.")
            return
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                if (!isProcessing && isRunning) {
                    scheduleRestart(1200L)
                }
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()?.trim().orEmpty()
                if (spoken.isNotEmpty()) {
                    handleHeardText(spoken)
                } else {
                    scheduleRestart(800L)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun startListeningLoop() {
        if (!isRunning || isProcessing) return
        mainHandler.post {
            try {
                val offline = !OfflineCommandParser.isInternetAvailable(this)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    if (offline) {
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    }
                }
                speechRecognizer?.startListening(intent)
            } catch (_: Exception) {
                scheduleRestart(2000L)
            }
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({ startListeningLoop() }, delayMs)
    }

    private fun handleHeardText(spoken: String) {
        val prefs = getSharedPreferences("voice_ai_prefs", MODE_PRIVATE)
        val wakeWord = prefs.getString("wake_word", "jarvis")?.trim()?.lowercase().orEmpty()
        val apiKey = prefs.getString("api_key", "")?.trim().orEmpty()

        val lower = spoken.lowercase()
        if (wakeWord.isNotEmpty() && !lower.contains(wakeWord)) {
            scheduleRestart(500L)
            return
        }

        val commandText = if (wakeWord.isNotEmpty()) {
            lower.substringAfter(wakeWord).trim().ifEmpty { spoken }
        } else {
            spoken
        }

        isProcessing = true
        emitLog("You: $commandText")
        serviceScope.launch {
            val offlineCmd = OfflineCommandParser.parse(this@VoiceListenerService, commandText)
            val cmd = when {
                offlineCmd != null -> offlineCmd
                OfflineCommandParser.isInternetAvailable(this@VoiceListenerService) ->
                    GeminiClient.askGemini(apiKey, commandText)
                else -> AssistantCommand(
                    action = "chat",
                    target = "",
                    message = "",
                    reply = "Internet band hai. Abhi Torch, Time, Battery, Alarm, Call ya App open bol sakte hain."
                )
            }

            val actionNote = ActionExecutor.execute(this@VoiceListenerService, cmd)
            val replyToSpeak = cmd.reply.ifBlank { actionNote }
            val tag = if (offlineCmd != null) "[Offline]" else "[AI]"
            emitLog("$tag $replyToSpeak")
            tts?.speak(replyToSpeak, TextToSpeech.QUEUE_FLUSH, null, "ai_reply")
            isProcessing = false
            scheduleRestart(2500L)
        }
    }

    private fun emitLog(message: String) {
        val intent = Intent(ACTION_LOG).apply {
            setPackage(packageName)
            putExtra(EXTRA_TEXT, message)
        }
        sendBroadcast(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Voice AI Background Listener",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(content: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Voice AI Assistant Active")
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_assistant)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }
}
