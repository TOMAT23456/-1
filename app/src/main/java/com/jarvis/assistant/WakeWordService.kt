
package com.jarvis.assistant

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
import java.net.URLEncoder
import java.util.Locale

class WakeWordService : Service() {

    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())

    private var active = false
    private var awaitingCommand = false
    private var listening = false

    override fun onCreate() {
        super.onCreate()
        createChannel()

        startForeground(
            NOTIFICATION_ID,
            notification("Скажи «Джарвис»")
        )
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "JARVIS — голосовой режим",
                NotificationManager.IMPORTANCE_LOW
            )

            channel.description = "Фоновое голосовое управление"

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun notification(message: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, WakeWordService::class.java)
                .setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }

        builder
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS активен")
            .setContentText(message)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Остановить",
                stopIntent
            )

        return builder.build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification(message))
    }

    private fun startRecognition() {
        if (!active || listening) return

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateNotification("Распознавание речи недоступно")
            stopSelf()
            return
        }

        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(this)

                recognizer?.setRecognitionListener(
                    object : RecognitionListener {

                        override fun onReadyForSpeech(params: Bundle?) {
                            listening = true
                        }

                        override fun onBeginningOfSpeech() {}

                        override fun onRmsChanged(rmsdB: Float) {}

                        override fun onBufferReceived(buffer: ByteArray?) {}

                        override fun onEndOfSpeech() {}

                        override fun onEvent(
                            eventType: Int,
                            params: Bundle?
                        ) {}

                        override fun onPartialResults(
                            partialResults: Bundle?
                        ) {}

                        override fun onError(error: Int) {
                            listening = false
                            scheduleRestart(1200)
                        }

                        override fun onResults(results: Bundle?) {
                            listening = false

                            val spoken = results
                                ?.getStringArrayList(
                                    SpeechRecognizer.RESULTS_RECOGNITION
                                )
                                ?.firstOrNull()
                                .orEmpty()

                            if (spoken.isNotBlank()) {
                                processSpeech(spoken)
                            }

                            scheduleRestart(700)
                        }
                    }
                )
            }

            val speechIntent = Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
            ).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE,
                    "ru-RU"
                )
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,
                    "ru-RU"
                )
                putExtra(
                    RecognizerIntent.EXTRA_PREFER_OFFLINE,
                    false
                )
                putExtra(
                    RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                    false
                )
                putExtra(
                    RecognizerIntent.EXTRA_MAX_RESULTS,
                    3
                )
            }

            recognizer?.startListening(speechIntent)

        } catch (_: Exception) {
            listening = false
            scheduleRestart(1500)
        }
    }

    private fun scheduleRestart(delay: Long) {
        if (!active) return

        handler.removeCallbacks(restartRunnable)
        handler.postDelayed(restartRunnable, delay)
    }

    private val restartRunnable = Runnable {
        if (!active) return@Runnable

        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }

        listening = false
        startRecognition()
    }

    private fun processSpeech(raw: String) {
        val text = raw.trim()
        val lower = text.lowercase(Locale.ROOT)

        if (awaitingCommand) {
            awaitingCommand = false
            runCommand(text)
            updateNotification("Скажи «Джарвис»")
            return
        }

        val match = Regex(
            "джарвис|jarvis",
            RegexOption.IGNORE_CASE
        ).find(lower) ?: return

        val command = text
            .substring(match.range.last + 1)
            .trim(' ', ',', '.', '!', '?')

        if (command.isBlank()) {
            awaitingCommand = true
            updateNotification("Слушаю команду…")
        } else {
            runCommand(command)
            updateNotification("Скажи «Джарвис»")
        }
    }

    private fun runCommand(command: String) {
        val lower = command.lowercase(Locale.ROOT)

        val url = when {
            lower.startsWith("youtube ") ||
            lower.startsWith("ютуб ") ||
            lower.startsWith("найди видео ") -> {

                val query = command
                    .replace(
                        Regex("(?i)^youtube\\s+"), ""
                    )
                    .replace(
                        Regex("(?i)^ютуб\\s+"), ""
                    )
                    .replace(
                        Regex("(?i)^найди видео\\s+"), ""
                    )
                    .trim()

                "https://www.youtube.com/results?search_query=" +
                    URLEncoder.encode(query, "UTF-8")
            }

            else -> {
                "https://www.google.com/search?q=" +
                    URLEncoder.encode(command, "UTF-8")
            }
        }

        try {
            val intent = Intent(
                Intent.ACTION_VIEW,
                android.net.Uri.parse(url)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            startActivity(intent)

        } catch (_: Exception) {
            updateNotification("Не удалось открыть результат")
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        if (intent?.action == ACTION_STOP) {
            stopService()
            return START_NOT_STICKY
        }

        active = true
        startRecognition()

        return START_STICKY
    }

    private fun stopService() {
        active = false
        handler.removeCallbacksAndMessages(null)

        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }

        recognizer = null
        listening = false

        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }

        stopSelf()
    }

    override fun onDestroy() {
        active = false
        handler.removeCallbacksAndMessages(null)

        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }

        recognizer = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "jarvis_voice_channel"
        private const val NOTIFICATION_ID = 7124
        private const val ACTION_STOP =
            "com.jarvis.assistant.STOP_WAKE_SERVICE"
    }
}
