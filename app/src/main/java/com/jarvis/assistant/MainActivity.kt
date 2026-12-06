package com.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.widget.*
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var output: TextView
    private lateinit var input: EditText
    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    private val speechRequest = 41

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        buildUi()
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 20)
            setBackgroundColor(0xFFF4F6F8.toInt())
        }
        val title = TextView(this).apply {
            text = "J.A.R.V.I.S."
            textSize = 28f
            setTextColor(0xFF102A43.toInt())
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "Голосовой помощник • интернет-поиск"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFF52606D.toInt())
        }
        input = EditText(this).apply {
            hint = "Напиши команду или нажми микрофон"
            textSize = 16f
            minLines = 2
            setPadding(14, 12, 14, 12)
        }
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val mic = Button(this).apply { text = "🎙 Голос" }
        val run = Button(this).apply { text = "Выполнить" }
        buttons.addView(mic, LinearLayout.LayoutParams(0, -2, 1f))
        buttons.addView(run, LinearLayout.LayoutParams(0, -2, 1f))
        output = TextView(this).apply {
            text = "Готов к работе. Примеры:\n• найди погоду в Астане\n• позвони +77001234567\n• напиши +77001234567 привет\n• прочитай ...\n• перескажи ..."
            textSize = 16f
            setTextColor(0xFF243B53.toInt())
            setPadding(14, 18, 14, 18)
        }
        val scroll = ScrollView(this).apply { addView(output) }
        page.addView(title)
        page.addView(subtitle)
        page.addView(input, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 22 })
        page.addView(buttons)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(page)
        mic.setOnClickListener { startSpeech() }
        run.setOnClickListener { handleCommand(input.text.toString().trim()) }
    }

    private fun startSpeech() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 50)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Скажите команду")
        }
        try { startActivityForResult(intent, speechRequest) }
        catch (_: Exception) { show("На устройстве не найдено приложение распознавания речи.") }
    }

    @Deprecated("Deprecated by Android API; retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == speechRequest && resultCode == RESULT_OK) {
            val words = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            input.setText(words)
            handleCommand(words)
        }
    }

    private fun handleCommand(raw: String) {
        val cmd = raw.trim()
        if (cmd.isBlank()) return
        val lower = cmd.lowercase(Locale("ru"))
        when {
            lower.startsWith("позвони ") || lower.startsWith("набери ") -> {
                val number = cmd.substringAfter(' ').replace(" ", "")
                val uri = Uri.parse("tel:${Uri.encode(number)}")
                try { startActivity(Intent(Intent.ACTION_DIAL, uri)); show("Открыл набор номера: $number") }
                catch (_: Exception) { show("Не удалось открыть приложение телефона.") }
            }
            lower.startsWith("напиши ") || lower.startsWith("отправь смс ") -> {
                val rest = cmd.substringAfter(' ')
                val parts = rest.split(" ", limit = 2)
                if (parts.size < 2) { show("Скажи: «напиши номер текст сообщения»."); return }
                val number = parts[0]
                val message = parts[1]
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}"))
                    .putExtra("sms_body", message)
                try { startActivity(intent); show("Открыл SMS с подготовленным текстом. Проверь и нажми «Отправить».") }
                catch (_: Exception) { show("Не удалось открыть приложение SMS.") }
            }
            lower.startsWith("прочитай ") -> {
                val text = cmd.substringAfter(' ')
                show(text)
                speak(text)
            }
            lower.startsWith("перескажи ") || lower.startsWith("сократи ") -> {
                val text = cmd.substringAfter(' ')
                val summary = summarize(text)
                show(summary)
                speak(summary)
            }
            lower.startsWith("найди ") || lower.startsWith("поищи ") || lower.startsWith("что такое ") -> {
                val query = cmd.substringAfter(' ')
                searchWeb(query)
            }
            lower.startsWith("открой ") -> {
                val app = cmd.substringAfter(' ').trim()
                val url = when {
                    app.contains("youtube", true) || app.contains("ютуб", true) -> "https://m.youtube.com"
                    app.contains("telegram", true) || app.contains("телеграм", true) -> "https://t.me"
                    app.contains("google", true) || app.contains("гугл", true) -> "https://google.com"
                    else -> "https://www.google.com/search?q=" + enc(app)
                }
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                show("Открываю: $app")
            }
            else -> {
                show("Пока не распознал команду. Для поиска скажи «найди ...», для звонка — «позвони номер», для SMS — «напиши номер текст».")
                speak("Не распознал команду. Попробуй сформулировать иначе.")
            }
        }
    }

    private fun searchWeb(query: String) {
        show("Ищу в интернете: $query")
        thread {
            try {
                val url = "https://html.duckduckgo.com/html/?q=" + enc(query)
                val doc = Jsoup.connect(url).userAgent("Mozilla/5.0").timeout(12000).get()
                val results = doc.select("a.result__a").take(6)
                val text = if (results.isEmpty()) {
                    "Результаты не получены. Открываю поиск в браузере."
                } else {
                    results.mapIndexed { i, a -> "${i + 1}. ${a.text()}\n${a.absUrl("href")}" }.joinToString("\n\n")
                }
                runOnUiThread {
                    show(text)
                    if (results.isEmpty()) {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${enc(query)}")))
                    } else speak("Нашёл ${results.size} ссылок. Они показаны на экране.")
                }
            } catch (_: Exception) {
                runOnUiThread {
                    show("Не удалось получить результаты. Открываю поиск в браузере.")
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${enc(query)}")))
                }
            }
        }
    }

    private fun summarize(text: String): String {
        val sentences = text.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
        if (sentences.size <= 2) return text
        val words = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 3 }
        val freq = words.groupingBy { it }.eachCount()
        return sentences.mapIndexed { i, s ->
            val score = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).sumOf { freq[it] ?: 0 }
            Triple(i, s, score)
        }.sortedByDescending { it.third }.take((sentences.size / 3).coerceAtLeast(2))
            .sortedBy { it.first }.joinToString(" ") { it.second }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun show(text: String) { output.text = text }
    private fun speak(text: String) {
        if (ttsReady) tts.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, "jarvis-utterance")
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            val result = tts.setLanguage(Locale("ru", "RU"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED)
                show("Русский голос TTS не установлен. Установи русский голос в настройках синтеза речи Android.")
        }
    }

    override fun onDestroy() {
        if (::tts.isInitialized) { tts.stop(); tts.shutdown() }
        super.onDestroy()
    }
}
