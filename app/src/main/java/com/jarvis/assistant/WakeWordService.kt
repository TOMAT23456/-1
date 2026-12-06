
package com.jarvis.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener as AndroidRecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

class WakeWordService : Service() {

    private val handler = Handler(Looper.getMainLooper())

    private var active = false
    private var loadingModel = false
    private var awaitingCommand = false

    private var model: Model? = null
    private var voskRecognizer: Recognizer? = null
    private var speechService: SpeechService? = null
    private var onlineRecognizer: SpeechRecognizer? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()

        startForeground(
            NOTIFICATION_ID,
            notification("Подготовка офлайн-распознавания...")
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

    private fun loadModel() {
        if (loadingModel || model != null || !active) return

        loadingModel = true
        updateNotification("Загружаю русскую офлайн-модель...")

        StorageService.unpack(
            this,
            "model-android",
            "model",
            { loadedModel ->
                loadingModel = false

                if (!active) {
                    loadedModel.close()
                    return@unpack
                }

                model = loadedModel
                startVosk()
            },
            { exception ->
                loadingModel = false
                updateNotification(
                    "Ошибка загрузки модели: ${exception.message}"
                )
            }
        )
    }

    private fun startVosk() {
        if (!active || awaitingCommand || model == null) return

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            updateNotification("Нет разрешения на микрофон")
            stopSelf()
            return
        }

        try {
            stopVosk()

            voskRecognizer = Recognizer(model, 16000.0f)
            speechService = SpeechService(voskRecognizer, 16000.0f)

            speechService?.startListening(object : RecognitionListener {

                override fun onPartialResult(hypothesis: String?) {
                    // Частичные результаты игнорируем,
                    // чтобы не было ложных срабатываний.
                }

                override fun onResult(hypothesis: String?) {
                    if (!active || awaitingCommand) return

                    val recognizedText = extractText(hypothesis)

                    if (recognizedText.isNotBlank()) {
                        checkWakeWord(recognizedText)
                    }
                }

                override fun onFinalResult(hypothesis: String?) {
                    if (!active || awaitingCommand) return

                    val recognizedText = extractText(hypothesis)

                    if (recognizedText.isNotBlank()) {
                        checkWakeWord(recognizedText)
                    }
                }

                override fun onError(exception: Exception?) {
                    if (!active || awaitingCommand) return

                    updateNotification("Перезапуск офлайн-распознавания...")
                    scheduleVoskRestart(1500)
                }

                override fun onTimeout() {
                    if (active && !awaitingCommand) {
                        scheduleVoskRestart(500)
                    }
                }
            })

            updateNotification("Скажи «Джарвис»")

        } catch (exception: Exception) {
            updateNotification(
                "Ошибка Vosk: ${exception.message}"
            )
            scheduleVoskRestart(3000)
        }
    }

    private fun extractText(json: String?): String {
        if (json.isNullOrBlank()) return ""

        return try {
            JSONObject(json).optString("text", "")
                .lowercase(Locale.ROOT)
                .trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun checkWakeWord(text: String) {
        val wakeWord = Regex(
            "\\b(джарвис|jarvis)\\b",
            RegexOption.IGNORE_CASE
        )

        if (wakeWord.containsMatchIn(text)) {
            startOnlineCommandRecognition()
        }
    }

    private fun startOnlineCommandRecognition() {
        if (!active || awaitingCommand) return

        awaitingCommand = true
        stopVosk()

        updateNotification("Джарвис слушает команду...")

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateNotification("Онлайн-распознавание недоступно")
            awaitingCommand = false
            scheduleVoskRestart(2000)
            return
        }

        try {
            onlineRecognizer =
                SpeechRecognizer.createSpeechRecognizer(this)

            onlineRecognizer?.setRecognitionListener(
                object : AndroidRecognitionListener {

                    override fun onReadyForSpeech(params: Bundle?) {
                        updateNotification("Говори команду...")
                    }

                    override fun onBeginningOfSpeech() {}

                    override fun onRmsChanged(rmsdB: Float) {}

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        updateNotification("Обрабатываю команду...")
                    }

                    override fun onError(error: Int) {
                        finishOnlineRecognition(null)
                    }

                    override fun onResults(results: Bundle?) {
                        val command = results
                            ?.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION
                            )
                            ?.firstOrNull()

                        finishOnlineRecognition(command)
                    }

                    override fun onPartialResults(
                        partialResults: Bundle?
                    ) {}

                    override fun onEvent(
                        eventType: Int,
                        params: Bundle?
                    ) {}
                }
            )

            val intent = Intent(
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
                    RecognizerIntent.EXTRA_MAX_RESULTS,
                    3
                )
            }

            onlineRecognizer?.startListening(intent)

        } catch (_: Exception) {
            finishOnlineRecognition(null)
        }
    }

    private fun finishOnlineRecognition(command: String?) {
        if (!awaitingCommand) return

        awaitingCommand = false

        try {
            onlineRecognizer?.cancel()
            onlineRecognizer?.destroy()
        } catch (_: Exception) {
        }

        onlineRecognizer = null

        if (!command.isNullOrBlank()) {
            runCommand(command.trim())
        } else {
            updateNotification("Команда не распознана")
        }

        scheduleVoskRestart(1200)
    }

    private fun scheduleVoskRestart(delay: Long) {
        if (!active) return

        handler.removeCallbacks(voskRestartRunnable)
        handler.postDelayed(voskRestartRunnable, delay)
    }

    private val voskRestartRunnable = Runnable {
        if (active && !awaitingCommand) {
            startVosk()
        }
    }

    private fun stopVosk() {
        try {
            speechService?.cancel()
            speechService?.shutdown()
        } catch (_: Exception) {
        }

        speechService = null

        try {
            voskRecognizer?.close()
        } catch (_: Exception) {
        }

        voskRecognizer = null
    }

    private fun runCommand(command: String) {
        val lower = command.lowercase(Locale.ROOT)

        val url = when {
            lower.startsWith("youtube ") ||
            lower.startsWith("ютуб ") ||
            lower.startsWith("найди видео ") -> {

                val query = command
                    .replace(Regex("(?i)^youtube\\s+"), "")
                    .replace(Regex("(?i)^ютуб\\s+"), "")
                    .replace(Regex("(?i)^найди видео\\s+"), "")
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
            updateNotification("Скажи «Джарвис»")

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

        if (model != null) {
            startVosk()
        } else {
            loadModel()
        }

        return START_STICKY
    }

    private fun stopService() {
        active = false
        awaitingCommand = false

        handler.removeCallbacksAndMessages(null)

        try {
            onlineRecognizer?.cancel()
            onlineRecognizer?.destroy()
        } catch (_: Exception) {
        }

        onlineRecognizer = null

        stopVosk()

        try {
            model?.close()
        } catch (_: Exception) {
        }

        model = null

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
            onlineRecognizer?.cancel()
            onlineRecognizer?.destroy()
        } catch (_: Exception) {
        }

        onlineRecognizer = null
        stopVosk()

        try {
            model?.close()
        } catch (_: Exception) {
        }

        model = null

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
