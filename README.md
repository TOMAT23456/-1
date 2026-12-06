# JARVIS — Android voice assistant (prototype)

Android prototype for Russian voice commands, speech output, web search, text reading and message/call handoff.

## Implemented in this prototype
- Speech input through Android's speech-recognition activity (availability and internet use depend on the device/provider).
- Russian text-to-speech through Android TTS (voice data may need to be installed).
- Web search via DuckDuckGo HTML results, with browser fallback.
- `позвони номер` opens the dialer; the user confirms the call.
- `напиши номер текст` opens the SMS app with a prepared draft; the user confirms sending.
- `прочитай текст` reads text aloud.
- `перескажи текст` makes a simple extractive summary (not an LLM summary).
- `открой YouTube/Telegram/Google` opens the relevant site.

## Important limitations
This is a working starter prototype, not a full JARVIS AI. It does not yet include a local LLM, continuous wake-word listening, contact-name resolution, WhatsApp/Telegram message sending, arbitrary screen control, or reading notifications. It does not send calls or SMS silently: Android opens the relevant app so the user can confirm.
Search requires internet. Speech recognition and TTS depend on services and language packs available on the phone.

## Build APK with GitHub Actions
1. Create a public or private GitHub repository.
2. Upload the *contents* of this project to the repository root (including `.github/workflows/android.yml`).
3. Open **Actions** → **Build JARVIS APK** → **Run workflow**.
4. Download the `JARVIS-debug-APK` artifact and install `app-debug.apk` on the phone.
