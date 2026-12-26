# Kailash — Android voice assistant

A native Android assistant (Kotlin, Jetpack Compose, Material 3) that you talk to in **English (India)** or **Tamil**.
Gemini understands the request through **function calling**; the app then runs one of six explicitly declared
actions. The model can never run arbitrary code or invent actions.

| Say… | What happens |
|---|---|
| "Turn on the flashlight" / "டார்ச் லைட்டை ஆன் பண்ணு" | Torch on/off |
| "Set an alarm for 6:30 AM called gym" | Opens the **Clock** app with the time and label for you to confirm |
| "Open WhatsApp" | Launches an installed app by name (fuzzy-matched) |
| "Play Ilayaraja songs" | Searches **Spotify**; falls back to the browser if Spotify isn't installed |
| "Add dentist tomorrow at 4 pm to my calendar" | Opens **Calendar** pre-filled with title / time / duration |
| "Call Ravi" | Finds the contact, reads back who it will call, and **asks yes/no** before dialing |
| "Text Priya I'm running late" | Reads the message back, **asks yes/no**, then sends the SMS and reports whether the phone sent it |
| "WhatsApp Ravi that dinner is at 8" | Reads it back, **asks yes/no**, then opens the WhatsApp chat pre-filled; you tap send (WhatsApp has no send API for other apps) |
| "What's the weather in Chennai?" / "Search for …" | Opens a web search; general-knowledge questions are answered directly |
| "Send a message to Priya" | Asks "What should it say?", listens, then continues. Say "cancel" to stop |
| "Read my notifications" / "Any WhatsApp messages?" | Reads up to 5 current notifications aloud (needs Settings → Read notifications). Contents stay on the phone, are not saved in history, and one-time codes are hidden |
| "Take me to Chennai Central" | Starts directions in Google Maps (or another map app / browser) |
| "Set a timer for 5 minutes" | Opens Clock with the timer |
| "Remind me to take medicine at 9" | Says the resolved date and time, then notifies you then. Manage in Settings → Reminders |
| Home-screen widget / quick-settings tile | One tap opens the app and starts listening |
| "Close this app" / "Go home" | Goes to the home screen (Android does not allow force-closing other apps) |
| "Light up" (wake phrase) | Hands-free: acknowledges, then listens for the command |

Unclear or unsupported requests get a spoken and visible explanation instead of an action.

## Setup

Requirements: JDK 17+, Android SDK (platform 35, build-tools 35), an Android 8.0+ (API 26) phone.

```bash
cd voice-assistant-android
cp local.properties.example local.properties   # git-ignored
# edit local.properties: set sdk.dir and GEMINI_API_KEY
./gradlew testDebugUnitTest      # unit tests
./gradlew assembleDebug          # -> app/build/outputs/apk/debug/app-debug.apk
```

Install on a phone: enable *Developer options → USB debugging*, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`
(or copy the APK to the phone and open it, allowing "install unknown apps" for your file manager).

### Configuration (`local.properties`, never committed)

| Key | Purpose |
|---|---|
| `sdk.dir` | Android SDK path |
| `GEMINI_API_KEY` | Development key from <https://aistudio.google.com/app/apikey> |
| `GEMINI_MODEL` | Optional, default `gemini-2.5-flash` |
| `GEMINI_PROXY_URL` | Optional. If set, requests go to your backend instead and no key is needed in the app |

If the key is missing the app still runs and shows a clear "no API key" message.

### ⚠️ API key security

`GEMINI_API_KEY` is compiled into the APK (`BuildConfig`). **That is not secure**: anyone with the APK can extract it.
Use it only for development, restrict/rotate the key in Google AI Studio, and never publish an APK built with a real key.

**Production-safe option — backend proxy.** Keep the key on a server, authenticate your app's users there, apply
rate limits, and set `GEMINI_PROXY_URL=https://your-server/assist`. The app POSTs the same JSON body as Gemini's
`generateContent` and expects the same JSON response, so the proxy is a thin pass-through:

```js
// Node/Express sketch: key lives only in the server environment
app.post('/assist', requireUserAuth, rateLimit, async (req, res) => {
  const r = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'x-goog-api-key': process.env.GEMINI_API_KEY },
    body: JSON.stringify(req.body),
  });
  res.status(r.status).type('json').send(await r.text());
});
```

## Hands-free mode

1. The model is **bundled in the APK** when you run `scripts/fetch-wake-model.sh` before building (it is git-ignored,
   68 MB); on first launch it is copied to private storage. Without it, **Settings → Download model** fetches it once
   (~40 MB, alphacephei.com over HTTPS). This is the small offline *Vosk* English model, used with a grammar limited to "light up", so wake-word audio is
   processed on the phone and never uploaded.
2. **Start listening.** A microphone **foreground service** starts with an ongoing notification (with a *Stop* button).
3. Say **"Light up"** → the assistant says "Hello Kailash", releases the mic to the speech recogniser, runs your
   command, then resumes wake-word listening. *Stop* in the notification or app ends it.
4. Optional: **battery optimisation** exemption (so OEMs don't kill the service) and a **floating mic bubble**
   (needs "Display over other apps"). Both are explained in a dialog first and only requested when you tap them.
   The overlay also lets the assistant open Clock/Calendar while another app is in front; without it, the assistant posts a
   tap-to-open notification instead (Android blocks background activity launches).

## Permissions (all requested only when needed, with an explanation first)

| Permission | When it is requested |
|---|---|
| Microphone | First time you tap the mic, or start wake-word listening |
| Camera | First flashlight command (used only for the torch; no photos) |
| Contacts | First "call <name>" or "text <name>" |
| SMS (SEND_SMS) | After you say *yes* to an SMS. If denied, the messaging app opens pre-filled. The app cannot read messages |
| Phone (CALL_PHONE) | After you say *yes* to a call. If denied, the dialer opens pre-filled instead |
| Notifications (Android 13+) | When starting hands-free mode |
| Notification access | Only if you turn on reading notifications in Settings. On Android 13+ a sideloaded APK may first need App info → ⋮ → "Allow restricted settings" |
| Display over other apps | Only if you enable the floating shortcut |

## Safety design

* Gemini may only return calls to the declared functions (thirteen actions, plus `ask_user` for follow-up questions); `ActionParser` validates every argument (ranges, enums,
  ISO date, lengths, control characters) and rejects unknown functions. Only the first call is executed.
* **Calls never happen silently**: contact → (if ambiguous: choose) → read back name/type/last digits → yes/no (voice or
  buttons) → dial. Silence or an unclear answer three times cancels. A "no" anywhere in the answer wins over "yes".
* **Messages never go out silently** either: the full text and recipient are read back and need a yes. Over-long messages are
  rejected, not shortened.
* **Emergency numbers are blocked** (100/101/102/108/112/181/1091/1098/911/999/000…, any ≤3-digit code, with or without
  country/trunk prefixes, spoken digits in English/Tamil, and names like "police"/"ambulance"). Checked when parsing,
  when resolving contacts, and again right before dialing. USSD codes (`*`/`#`) are rejected.
* History is a private JSON file in app-internal storage (`allowBackup=false`, excluded from device transfer), capped
  at 200 entries, numbers shown masked, with a *Clear history* button.

## Project layout

```
app/src/main/kotlin/com/nestfinder/voice/
  AssistantEngine.kt      state machine: listen → Gemini → validate → execute → speak (+ confirm/choose/permission)
  ai/                     ActionCatalog (declared functions), ActionParser (validation), GeminiProtocol/Client
  actions/                AssistantAction, ActionExecutor (explicit intents), ContactMatcher, AppMatcher,
                          PhoneNumbers (validation + emergency block), ReplyParser (yes/no/choice), launcher, flashlight
  speech/                 SpeechInput (SpeechRecognizer), SpeechOutput (TextToSpeech)
  wake/                   WakeModelStore, WakeWordDetector (Vosk), WakeWordService (microphone foreground service)
  overlay/                FloatingShortcutService
  data/                   HistoryRepository, SettingsRepository
  ui/                     Compose: AppRoot, Assistant / History / Settings screens, PermissionHost, theme
app/src/test/kotlin/…     49 unit tests (action parsing, contact matching, emergency safety, replies, Gemini)
```

## Known limitations

* Speech recognition uses the phone's Google speech service; Tamil and English (India) need that language available
  (and online unless the offline pack is installed). Tamil replies are spoken only if a Tamil TTS voice is installed;
  otherwise they are shown as text and a hint links to the voice settings.
* The wake phrase is English-only and uses a small model, so expect occasional false triggers/misses in noise.
* Alarm and calendar actions open the system apps for you to confirm; they don't save silently by design.
* Background-launch and microphone-in-background rules vary by Android version/OEM; battery-optimisation settings may
  need adjusting on some phones.
