
package com.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.*
import java.net.URLEncoder
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var output: TextView
    private lateinit var input: EditText
    private lateinit var tts: TextToSpeech
    private var ttsReady = false

    private val speechRequest = 41
    private val wakePermissionRequest = 73
    private val prefs by lazy { getSharedPreferences("jarvis_notes", MODE_PRIVATE) }

    private val bg = 0xFF0B1220.toInt()
    private val panel = 0xFF172235.toInt()
    private val white = 0xFFF3F7FC.toInt()
    private val muted = 0xFF9FB0C5.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        buildUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 18)
            setBackgroundColor(bg)
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        heading.addView(TextView(this).apply {
            text = "J.A.R.V.I.S."
            textSize = 27f
            setTextColor(white)
            setTypeface(null, android.graphics.Typeface.BOLD)
        })

        heading.addView(TextView(this).apply {
            text = "PERSONAL ASSISTANT • ONLINE"
            textSize = 10f
            setTextColor(muted)
        })

        top.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(actionButton("🎙 Фон") { requestWakeService() })
        top.addView(actionButton("⚙") { showSettings() })
        root.addView(top)

        root.addView(TextView(this).apply {
            text = "● Система готова"
            textSize = 13f
            setTextColor(0xFF72D6A0.toInt())
            setPadding(0, 18, 0, 14)
        })

        val commandCard = card()

        commandCard.addView(TextView(this).apply {
            text = "КОМАНДА"
            textSize = 11f
            setTextColor(muted)
        })

        input = EditText(this).apply {
            hint = "Напиши или продиктуй команду…"
            setHintTextColor(0xFF71839A.toInt())
            setTextColor(white)
            textSize = 16f
            minLines = 2
            maxLines = 4
            setPadding(14, 12, 14, 12)
            setBackgroundColor(0xFF24344B.toInt())
        }

        commandCard.addView(input, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = 10
        })

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        actions.addView(actionButton("🎙 Голос") { startSpeech() },
            LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 6 })

        actions.addView(actionButton("Выполнить") { executeInput() },
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = 6 })

        commandCard.addView(actions, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = 10
        })

        root.addView(commandCard)

        val shortcuts = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        shortcuts.addView(actionButton("YouTube") {
            openYouTubeSearch(input.text.toString().trim())
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 4 })

        shortcuts.addView(actionButton("Заметки") {
            showNotes()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply {
            leftMargin = 4
            rightMargin = 4
        })

        shortcuts.addView(actionButton("Связь") {
            showConnectivity()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply {
            leftMargin = 4
        })

        root.addView(shortcuts, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = 10
        })

        val resultCard = card()

        resultCard.addView(TextView(this).apply {
            text = "ОТВЕТ JARVIS"
            textSize = 11f
            setTextColor(muted)
        })

        output = TextView(this).apply {
            text = "Готов к работе.\n\n" +
                "Примеры:\n" +
                "• найди новости технологий\n" +
                "• YouTube Minecraft\n" +
                "• WhatsApp +77001234567 Привет\n" +
                "• заметка купить продукты\n" +
                "• прочитай Привет"
            textSize = 15f
            setTextColor(white)
            setPadding(0, 12, 0, 8)
        }

        resultCard.addView(output)

        val scroll = ScrollView(this).apply {
            addView(resultCard)
        }

        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            topMargin = 12
        })

        setContentView(root)
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(16, 15, 16, 15)
        setBackgroundColor(panel)
    }

    private fun actionButton(label: String, action: () -> Unit) =
        Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            setTextColor(white)
            setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(0xFF29415F.toInt())
            )
            setOnClickListener { action() }
        }

    private fun requestWakeService() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)

            if (Build.VERSION.SDK_INT >= 33) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }

            requestPermissions(permissions.toTypedArray(), wakePermissionRequest)
            return
        }

        startWakeService()
    }

    private fun startWakeService() {
        try {
            val intent = Intent(this, WakeWordService::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            show("Фоновый голосовой режим запускается. Скажи «Джарвис».")
        } catch (e: Exception) {
            show("Не удалось запустить фоновый режим: ${e.message}")
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == wakePermissionRequest) {
            val micGranted =
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED

            if (micGranted) {
                startWakeService()
            } else {
                show("Для голосового режима нужен доступ к микрофону.")
            }
        }

        if (requestCode == 50 &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        ) {
            startSpeech()
        }
    }

    private fun executeInput() {
        val command = input.text.toString().trim()
        hideKeyboard()
        handleCommand(command)
    }

    private fun startSpeech() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 50)
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Скажите команду")
        }

        try {
            startActivityForResult(intent, speechRequest)
        } catch (_: Exception) {
            show("Не найдено приложение распознавания речи.")
        }
    }

    @Deprecated("Deprecated by Android API; retained for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == speechRequest && resultCode == RESULT_OK) {
            val words = data?.getStringArrayListExtra(
                RecognizerIntent.EXTRA_RESULTS
            )?.firstOrNull().orEmpty()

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
                openIntent(
                    Intent(Intent.ACTION_DIAL,
                        Uri.parse("tel:${Uri.encode(number)}")),
                    "Открыл номеронабиратель. Подтверди звонок."
                )
            }

            lower.startsWith("whatsapp ") ||
            lower.startsWith("ватсап ") ||
            lower.startsWith("вотсап ") ||
            lower.startsWith("напиши в whatsapp ") ||
            lower.startsWith("напиши в ватсап ") -> handleWhatsApp(cmd)

            lower.startsWith("youtube ") ||
            lower.startsWith("ютуб ") ||
            lower.startsWith("найди видео ") ||
            lower.startsWith("найди на youtube ") -> {
                val query = cmd.substringAfter(' ')
                    .replace(Regex("(?i)^на youtube\\s+"), "")
                    .replace(Regex("(?i)^видео\\s+"), "")
                    .trim()
                openYouTubeSearch(query)
            }

            lower.startsWith("заметка ") ||
            lower.startsWith("запиши заметку ") ||
            lower.startsWith("сохрани заметку ") -> {
                val note = cmd.substringAfter(' ')
                    .replace(Regex("(?i)^заметку\\s+"), "")
                    .trim()
                saveNote(note)
            }

            lower == "заметки" || lower == "покажи заметки" -> showNotes()

            lower.startsWith("прочитай ") -> {
                val text = cmd.substringAfter(' ')
                show(text)
                speak(text)
            }

            lower.startsWith("найди ") ||
            lower.startsWith("поищи ") ||
            lower.startsWith("что такое ") -> searchWeb(cmd.substringAfter(' '))

            lower.startsWith("открой ") -> openSite(cmd.substringAfter(' ').trim())

            lower.startsWith("напиши ") ||
            lower.startsWith("отправь смс ") -> handleSms(cmd)

            else -> show(
                "Команда не распознана. Попробуй: «найди …», " +
                "«YouTube …», «WhatsApp номер текст», «заметка …»."
            )
        }
    }

    private fun handleWhatsApp(cmd: String) {
        val rest = cmd.replace(
            Regex("(?i)^(whatsapp|ватсап|вотсап|напиши в whatsapp|напиши в ватсап)\\s*"),
            ""
        )

        val parts = rest.trim().split(Regex("\\s+"), limit = 2)

        if (parts.size < 2) {
            show("Формат: WhatsApp +77001234567 текст сообщения")
            return
        }

        val phone = parts[0].replace(Regex("[^+0-9]"), "")
        val message = parts[1]
        val url = "https://wa.me/${phone.removePrefix("+")}?text=${enc(message)}"

        openIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)),
            "Открываю WhatsApp с подготовленным сообщением. Отправь его вручную."
        )
    }

    private fun handleSms(cmd: String) {
        val rest = cmd.substringAfter(' ')
        val parts = rest.split(" ", limit = 2)

        if (parts.size < 2) {
            show("Формат SMS: напиши +77001234567 текст сообщения")
            return
        }

        val intent = Intent(
            Intent.ACTION_SENDTO,
            Uri.parse("smsto:${Uri.encode(parts[0])}")
        ).putExtra("sms_body", parts[1])

        openIntent(intent, "Проверь SMS и отправь самостоятельно.")
    }

    private fun openYouTubeSearch(query: String) {
        val q = query.ifBlank { "популярные видео" }
        openIntent(
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/results?search_query=${enc(q)}")
            ),
            "Ищу видео на YouTube: $q"
        )
    }

    private fun openSite(app: String) {
        val url = when {
            app.contains("youtube", true) || app.contains("ютуб", true) ->
                "https://youtube.com"
            app.contains("telegram", true) || app.contains("телеграм", true) ->
                "https://t.me"
            app.contains("google", true) || app.contains("гугл", true) ->
                "https://google.com"
            app.contains("whatsapp", true) || app.contains("ватсап", true) ->
                "https://whatsapp.com"
            else -> "https://www.google.com/search?q=${enc(app)}"
        }

        openIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Открываю: $app")
    }

    private fun searchWeb(query: String) {
        val q = query.ifBlank { "поиск" }
        openIntent(
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/search?q=${enc(q)}")
            ),
            "Открываю поиск: $q"
        )
    }

    private fun saveNote(note: String) {
        if (note.isBlank()) {
            show("Напиши текст заметки после команды «заметка».")
            return
        }

        val old = prefs.getString("items", "").orEmpty()
        val updated = (listOf(note) + old.split("\n")
            .filter { it.isNotBlank() }).take(100)

        prefs.edit().putString("items", updated.joinToString("\n")).apply()
        show("Заметка сохранена:\n$note")
    }

    private fun showNotes() {
        val notes = prefs.getString("items", "").orEmpty()
            .split("\n").filter { it.isNotBlank() }

        if (notes.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Заметки")
                .setMessage("Пока нет сохранённых заметок.")
                .setPositiveButton("Закрыть", null)
                .show()
            return
        }

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 4)
        }

        notes.forEachIndexed { i, note ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            row.addView(TextView(this).apply {
                text = "${i + 1}. $note"
                textSize = 15f
                setTextColor(0xFF172235.toInt())
            }, LinearLayout.LayoutParams(0, -2, 1f))

            row.addView(Button(this).apply {
                text = "×"
                isAllCaps = false
                setOnClickListener {
                    val newList = notes.toMutableList().also { it.removeAt(i) }
                    prefs.edit().putString("items", newList.joinToString("\n")).apply()
                    showNotes()
                }
            })

            list.addView(row)
        }

        val scroll = ScrollView(this).apply { addView(list) }

        AlertDialog.Builder(this)
            .setTitle("Сохранённые заметки")
            .setView(scroll)
            .setPositiveButton("Готово", null)
            .setNeutralButton("Удалить все") { _, _ ->
                prefs.edit().remove("items").apply()
                show("Все заметки удалены.")
            }
            .show()
    }

    private fun showConnectivity() {
        val options = arrayOf(
            "Настройки Wi-Fi и мобильной сети",
            "Настройки Bluetooth"
        )

        AlertDialog.Builder(this)
            .setTitle("Подключения")
            .setItems(options) { _, which ->
                val intent = if (which == 0) {
                    if (Build.VERSION.SDK_INT >= 29)
                        Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                    else Intent(Settings.ACTION_WIFI_SETTINGS)
                } else {
                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                }

                openIntent(intent, "Открыл системные настройки.")
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun showSettings() {
        val options = arrayOf(
            "Проверить голосовой ввод",
            "Настройки синтеза речи",
            "Настройки приложения"
        )

        AlertDialog.Builder(this)
            .setTitle("Настройки JARVIS")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> startSpeech()
                    1 -> openIntent(
                        Intent("com.android.settings.TTS_SETTINGS"),
                        "Открываю настройки голоса."
                    )
                    2 -> openIntent(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:$packageName")
                        ),
                        "Открываю настройки приложения."
                    )
                }
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun openIntent(intent: Intent, message: String) {
        try {
            startActivity(intent)
            show(message)
        } catch (_: Exception) {
            show("Не удалось открыть нужное приложение или системный экран.")
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun show(text: String) {
        output.text = text
    }

    private fun speak(text: String) {
        if (ttsReady) {
            tts.speak(
                text.take(3500),
                TextToSpeech.QUEUE_FLUSH,
                null,
                "jarvis-utterance"
            )
        }
    }

    private fun hideKeyboard() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(input.windowToken, 0)
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) tts.setLanguage(Locale("ru", "RU"))
    }

    override fun onDestroy() {
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
