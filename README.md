# HabitLair

A clean, privacy-first Android habit tracker, task manager, journal, and optional AI coach built with **Kotlin** and **Jetpack Compose (Material 3)**.

---

## Features

- **Flexible Habit Tracking**
  - **Yes / No** habits for simple daily check-ins
  - **Numeric** goals or limits with custom units
  - **Timer** habits with a built-in stopwatch
  - **Checklist** habits with ordered sub-items
  - Daily, custom repeat schedules, reminders, categories, colors, and icons
- **Tasks & Sub-tasks**
  - Priorities (Low / Medium / High), due dates & times, tags, time estimates, and linked habits
  - One-tap AI task breakdown into sub-tasks (preview before adding)
- **Journal**
  - Mood tracking, daily reflection prompts, tags, word counts, and "On this day" memories
  - Search with highlighted matches, date range & mood filters, and attachments
- **Optional AI Coach (Bring Your Own Key)**
  - Works with your own API key (Gemini, OpenRouter, or custom OpenAI-compatible endpoints)
  - Keys are stored encrypted on your device
  - Review and approve every AI proposal before it changes your data, with full **Undo / Change History**
- **Media & Voice Notes**
  - Attach photos, camera captures, files, and voice notes to habits, tasks, and journal entries
- **Optional Support & Donations**
  - Non-intrusive weekly banner that can be snoozed or turned off permanently in Settings

---

## Screenshots

<p align="center">
  <img src="screenshots/today.jpg" alt="Today Screen" width="220" />
  <img src="screenshots/tasks.jpg" alt="Tasks Screen" width="220" />
  <img src="screenshots/journal.jpg" alt="Journal Screen" width="220" />
  <img src="screenshots/aichat.jpg" alt="AI Coach Chat" width="220" />
</p>

| Today | Tasks | Journal | AI Coach |
| :---: | :---: | :---: | :---: |
| Daily habits, tasks & progress ring | Priorities, due dates & sub-tasks | Moods, tags, search & attachments | BYOK chat with preview & undo |

---

## Tech Stack

- **Language:** Kotlin
- **UI:** Jetpack Compose + Material 3
- **Build / CI:** Gradle + GitHub Actions (automated APK builds)
- **Local Storage:** On-device database & encrypted key storage

---

## Installation

1. Go to the **Releases** or **Actions** tab of this repository.
2. Download the latest signed `.apk` (verify with the SHA-256 checksum if provided).
3. Open the `.apk` on your Android device and allow installation from your browser/file manager if prompted.

---

## Building with GitHub Actions

This repository builds the APK automatically using GitHub Actions.  
Push your changes (or trigger the workflow manually from the **Actions** tab) to generate a fresh APK artifact.

---

## Support the Project

HabitLair is free and fully usable without donating. If you'd like to support ongoing development:

- **USDT (BNB Smart Chain / BEP20):** `0x512bB9B950d4b6176f2142F315A7aC6C6E45ACAa`
- **Solana (SOL):** `JCD81S9xs5a8jhkbBHuoXMFuDC4whVg1Z7jgkpYvkB56`
- **Bitcoin (BTC):** `bc1qvh7c26gfcnsn6c8u8prpgpfqp3u56xnm4sd5ye`

*(You can also find QR codes inside the app under **Support & Donate**.)*

---

## License

All rights reserved. See [LICENSE](LICENSE) for details.
