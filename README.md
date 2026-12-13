# HK CamScan 📱

A document scanner Android app — scan, enhance, OCR and PDF tools in one place.

**Developed by Haris Khan**

## 📥 Download APK

Download **`scanpro-ai.apk`** (the ScanPro build) from the **Releases** section of this repository, then open it on your Android phone to install. (You may need to allow "Install from unknown sources" for your browser/file manager.)

- Android 7.0 (API 24) or newer
- App version: 1.0
- APK file: `scanpro-ai.apk`

## ✨ Features

- **Document scanning** — camera scanner with document detection and image enhancement
- **Image processing** — clean up scans with filters and enhancement
- **OCR (text recognition)** — extract text from scanned documents
- **PDF tools** — view PDFs inside the app and use the built-in PDF toolkit
- **Document library** — organise, search and manage your scanned documents
- **AI assistant** — AI-powered help for your documents (requires a Gemini API key, see below)
- **Accounts & cloud profile** — sign in and keep your profile synced
- **Biometric lock** — protect your documents with fingerprint/face unlock
- **Guest mode** — use the app locally without an account

> Note: scanning, OCR and PDF features work without any API key. Only the AI assistant features need a Gemini API key.

## 🛠️ Build from source

**Prerequisites:** [Android Studio](https://developer.android.com/studio)

1. Clone this repository and open the project folder in Android Studio.
2. Let Gradle sync and fix any import incompatibilities.
3. (Optional, for AI features) Create a `.env` file in the project root and set your key — see `.env.example`:
   ```
   GEMINI_API_KEY=your_key_here
   ```
4. Run the app on an emulator or a physical device.

## 👨‍💻 Developer

**Haris Khan** — Full Stack Web Developer, Quetta, Pakistan
GitHub: [@hariskhan123786](https://github.com/hariskhan123786)
