# Voice Notes

An accessible, keypad-friendly Android application designed for high-quality audio recording, voice note management, and auditory navigation. Featuring continuous background recording via a Foreground Service, Room database persistence, Text-to-Speech (TTS) spoken guidance, custom T9 character entry, and dedicated hardware key shortcuts.

---

## Table of Contents
1. [Key Features](#key-features)
2. [Hardware Shortcuts & Keypad Navigation](#hardware-shortcuts--keypad-navigation)
3. [T9 Text Input Mapping](#t9-text-input-mapping)
4. [Architecture & Technology Stack](#architecture--technology-stack)
5. [Permissions](#permissions)
6. [Getting Started & Building](#getting-started--building)
7. [Project Structure](#project-structure)

---

## Key Features

- 🎙️ **Foreground Audio Recording**: Continuously captures 16-bit PCM mono audio at 44.1 kHz using `AudioRecord`, automatically converting streams into standard `.wav` files via a persistent Foreground Service (`RecordingService`).
- 🔊 **Text-to-Speech (TTS) Auditory Feedback**: Integrated `TextToSpeech` engine provides spoken instructions upon launch, audio readbacks for search queries, selected note titles, confirmation prompts, and system status alerts.
- ⌨️ **Physical Keypad & Accessibility Shortcuts**: Key-driven interaction model engineered for feature phones, accessible hardware keypads, or external numerical keypads.
- 🔤 **Built-in T9 Multi-tap Text Entry**: Custom character input system with delayed key-settle processing for typing note titles and search queries on physical numpads.
- 💾 **Local Database Persistence**: Powered by AndroidX Room (`AppDatabase`) for quick saving, deleting, and real-time filtering/searching of stored voice recordings.
- 🔒 **Soft Keyboard Suppression**: Uses a custom `CommandModeEditText` to suppress on-screen soft keyboards and route focus cleanly to physical hardware keys.

---

## Hardware Shortcuts & Keypad Navigation

The app intercepts hardware keypresses globally (`dispatchKeyEvent`) to allow full hands-free / blind-accessible operation:

| Key / Control | Action Description |
| :--- | :--- |
| **`/`** or **`NUMPAD_DIVIDE`** | **Start / Stop Recording**: Toggles the foreground audio recording process. |
| **`+`** or **`NUMPAD_ADD`** | **Next Voice Note**: Moves selection to the next voice note in the list and announces its title via TTS. |
| **`-`** or **`NUMPAD_SUBTRACT`** | **Previous Voice Note**: Moves selection to the previous voice note and announces its title via TTS. |
| **`*`** or **`NUMPAD_MULTIPLY`** | **Delete Prompt**: Stages the currently selected voice note for deletion with spoken confirmation. |
| **`ENTER` / `NUMPAD_ENTER`** *(1× Press)* | Read aloud active search query / dialog title; or confirm pending deletion if delete prompt active. |
| **`ENTER` / `NUMPAD_ENTER`** *(2× Press)* | Save voice note (when in Save dialog) or start playing audio for the selected note. |
| **`ENTER` / `NUMPAD_ENTER`** *(3× Press)* | Exit / Quit the Voice Notes application with TTS audio confirmation. |
| **`DEL` / `BACKSPACE`** | Cancel active deletion prompt; stop audio playback; or erase previous typed character in text fields. |

---

## T9 Text Input Mapping

Physical number keys map to characters using standard multi-tap T9 mechanics with a 700 ms auto-finalize timer:

| Keypad Button | Mapped Characters | Notes |
| :---: | :---: | :--- |
| `1` / `NUMPAD_1` | `p`, `q`, `r`, `s` | Multi-tap cycle |
| `2` / `NUMPAD_2` | `t`, `u`, `v` | Multi-tap cycle |
| `3` / `NUMPAD_3` | `w`, `x`, `y`, `z` | Multi-tap cycle |
| `4` / `NUMPAD_4` | `g`, `h`, `i` | Multi-tap cycle |
| `5` / `NUMPAD_5` | `j`, `k`, `l` | Multi-tap cycle |
| `6` / `NUMPAD_6` | `m`, `n`, `o` | Multi-tap cycle |
| `7` / `NUMPAD_7` | *(Reserved)* | Reserved for system shortcuts |
| `8` / `NUMPAD_8` | `a`, `b`, `c` | Multi-tap cycle |
| `9` / `NUMPAD_9` | `d`, `e`, `f` | Multi-tap cycle |
| `0` / `NUMPAD_0` | ` ` *(Space)* | Space character |

---

## Architecture & Technology Stack

- **Language**: Kotlin 2.3.0
- **UI & Accessibility**:
  - `MainActivity`: Central controller managing keypad events, TTS setup, and custom dialogs.
  - `CommandModeEditText`: Custom `AppCompatEditText` configured to disable soft keyboards (`showSoftInputOnFocus = false`, `inputType = EditorInfo.TYPE_NULL`) for clean hardware keypad input handling.
  - `VoiceNoteAdapter`: RecyclerView adapter presenting titles, timestamps, and deletion triggers.
- **Audio Processing**:
  - `RecordingService`: Foreground Android Service managing `AudioRecord` PCM 16-bit 44.1 kHz stream writing, converting `.pcm` to `.wav` headers, and broadcasting `RECORDING_SAVED`.
  - `MediaPlayer`: Audio playback engine.
- **Database & Storage**:
  - **Room Database** (`AppDatabase`, `VoiceNoteDao`, `VoiceNote` entity): Stores note titles, file paths, and epoch timestamps.
  - Internal storage (`filesDir`) for raw PCM and output WAV files (`REC_yyyyMMdd_HHmmss.wav`).

---

## Permissions

The app declares and manages the following permissions:

- `android.permission.RECORD_AUDIO`: Captures microphone input during recording sessions.
- `android.permission.FOREGROUND_SERVICE`: Runs the recording service continuously in the background.
- `android.permission.FOREGROUND_SERVICE_MICROPHONE`: Required for Android 14+ (API 34+) microphone foreground service types.
- `android.permission.POST_NOTIFICATIONS`: Displays active recording status notification on Android 13+ (API 33+).
- `android.permission.INTERNET`: Declared for network connectivity if needed.

---

## Getting Started & Building

### Prerequisites

- **Android Studio**: Android Studio Jellyfish / Ladybug / Meerkat (AGP 8.8+)
- **JDK**: Java Development Kit 21
- **Android SDK**: Compile SDK 37, Min SDK 26, Target SDK 36

### Building from Source

Using Gradle Wrapper from the project root:

```bash
# Build debug APK
./gradlew assembleDebug

# Run unit tests
./gradlew test
```

The compiled APK will be located at `app/build/outputs/apk/debug/app-debug.apk`.

---

## Project Structure

```
VoiceNotes/
├── app/
│   ├── build.gradle.kts           # Module build configuration & dependencies
│   └── src/
│       └── main/
│           ├── AndroidManifest.xml # Permissions, activities & services
│           ├── java/com/example/voicenotes/
│           │   ├── AppDatabase.kt          # Room Database definition
│           │   ├── CommandModeEditText.kt # Custom soft-keyboard suppressed EditText
│           │   ├── MainActivity.kt         # Keypad handling, TTS & UI logic
│           │   ├── RecordingService.kt     # Foreground audio recording service
│           │   ├── VoiceNote.kt            # Room Entity data class
│           │   ├── VoiceNoteAdapter.kt     # RecyclerView Adapter
│           │   └── VoiceNoteDao.kt         # Room DAO for search, insert & delete
│           └── res/                        # Layouts (activity_main, item_voice_note)
├── build.gradle.kts                # Root build script
├── settings.gradle.kts             # Gradle project settings
└── README.md                       # Documentation
```
