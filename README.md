# HabitLair

Native Android habit, task, journal and Pomodoro app with a bring-your-own-key AI coach.
Kotlin · Jetpack Compose · Material 3 (Material You) · MVVM · Room · DataStore · WorkManager/AlarmManager · Glance widget.

## Build
- **SDK:** compileSdk/targetSdk 36 (Android 16), AGP 8.13, Gradle 8.13, Kotlin 2.2.20, Compose BOM 2025.09.
- **GitHub:** push to GitHub; `.github/workflows/build.yml` builds a debug APK and uploads it as the `HabitLair-debug-apk` artifact (Actions tab → run → Artifacts).
  It also tries an R8-optimised APK (`HabitLair-optimised-apk`), which is much smoother than debug.
- **Android Studio:** open this folder (JDK 17), let it sync, run `app`.
- **Terminal:** Gradle 8.9+ → `gradle :app:assembleDebug`.

## Using it
- Tabs: Today, Tasks, Journal, Timer, AI. Settings is the gear on Today; categories and AI change history live there.
- Alarms ring: looping alarm sound + vibration + a full-screen alarm (Done / Snooze / Dismiss), even on the lock screen. Turn it off in Settings → Notifications & Alarms to get plain notifications.
- Time pickers let you type the digits or use the clock. Text fields have a mic button for voice typing.
- Attachments: Media, Camera (photo/video, torch, zoom), Audio recorder, Files. Icons only; Settings → Accessibility adds text labels.
- Tap a habit or task to act on it (tick, +1, timer, show checklist); hold it for Edit, Move, Details and Delete. The + on Today creates habits; the + on Tasks creates tasks.
- Repeat rules: every day, specific weekdays, days of the month, days of the year, some days per week/month/year, or every N days/weeks/months/years (optionally flexible).
- AI chats: start a new chat, switch between chats, delete chats; each shows when it started. The AI can create and edit habits of every kind, tasks, journal entries and Pomodoro presets, always after you confirm.
- Widgets are classic Android widgets (not Compose/Glance): tap a row to tick it; checklist items are listed and tickable.
- Package id is `com.habitlair.plus` (app name "HabitLair Plus"), so it installs next to older HabitLair builds.
- Timers keep running in the background (foreground service with a live notification): Pomodoro and the habit timers. Timer habits have their own timer on Today, in the Timer tab (Habit timer) and in the habit details; focus sessions linked to a timer habit add their minutes to it.
- Settings → Habit calendar shows which days each habit (or all together) was done, partly done or missed, and lets you fix past yes/no days.
- Settings → Notifications: choose Reminder (default) or Alarm for habit and task alerts.
- Back never leaves the app: it returns to Today, and does nothing on Today.
- Donations: the weekly banner (Today screen, never in the first 7 days, off for good via "No Begging"), a Donation screen with USDT (BEP20), Solana and Bitcoin QR codes, and Settings entries "Support & Donate" and "No Begging". Put your real wallet addresses in `data/DonationAddresses.kt`.
- Habits come in four kinds: yes/no, numeric value (goal or limit), timer, and checklist (done only when every item is checked). Each has its own control on the row; tapping the rest of the row does nothing. Long-press selects.
- Voice notes: the mic next to titles and notes records an audio note. Only the AI chat's mic turns speech into text.
- AI chat works only when an API is connected (Settings or the first-run sheet), supports photos/files, copy, reply, retry, and shows a plain-language reason when a request fails. The model list loads every model your key can use.
- Providers: Gemini, OpenAI, Anthropic (Claude), OpenRouter and any OpenAI-compatible endpoint. The AI also searches your whole journal for the words in your question (e.g. "when did I go to Karachi?") when context sharing is on.
- Three widgets (Material You, Midnight, Sunrise), each resizable down to 2 icons wide.
- Tap a habit or task row to tick it. Long-press to select, then Edit, Move (up/down), Details or Delete.
- Home-screen widget: tap a row to tick it; the circle on the right shows the state.
- First launch asks for notifications, exact alarms and (optional) microphone; each can be allowed or skipped.

## Layout
- `data/`   Room entities and DAOs, DataStore settings, encrypted API-key store, repository, zip backup/restore, streaks
- `ai/`     HTTP client (Gemini, OpenAI, OpenRouter, custom), tolerant JSON parser, chat proposals, apply and undo, offline generator
- `work/`   AlarmManager scheduler, notification channels, receivers, WorkManager maintenance worker
- `widget/` Glance home-screen widget
- `timer/`  Pomodoro engine (app-scoped)
- `ui/`     Compose screens, editors, onboarding, view models, theme

## Notes
- API keys live in EncryptedSharedPreferences; they only enter a backup if you tick "Include AI API keys" on export.
- Backups are .zip files (backup.json + media/) with everything, including attachments and AI chat history. Old .json backups still import.
- The AI coach never changes data until you confirm a proposal; each applied proposal is logged and can be undone.
- Cleartext HTTP is enabled so a custom endpoint such as a LAN Ollama server works.
