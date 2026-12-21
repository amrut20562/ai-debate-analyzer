<div align="center">
  <h1>🎙️ AI Debate Analyzer</h1>
  <p>A zero-budget, AI-powered system for recording, transcribing, analyzing, and scoring group discussions and debates.</p>
  
  [![FastAPI](https://img.shields.io/badge/Backend-FastAPI-009688?style=flat-square&logo=fastapi)](https://fastapi.tiangolo.com/)
  [![Android](https://img.shields.io/badge/Frontend-Android_Studio-3DDC84?style=flat-square&logo=android)](https://developer.android.com/studio)
  [![Ollama](https://img.shields.io/badge/AI_Model-Ollama-000000?style=flat-square&logo=ollama)](https://ollama.ai/)
  [![Whisper](https://img.shields.io/badge/Transcription-Faster_Whisper-blue?style=flat-square)](https://github.com/guillaumekln/faster-whisper)
</div>

---

## 📖 Overview

**AI Debate Analyzer** is a comprehensive software suite that brings the power of artificial intelligence to debate and group discussion analysis. Designed as a zero-budget project, it leverages state-of-the-art open-source models to process audio, transcribe speech, identify speakers, and evaluate arguments. 

The system consists of two main components:
1. **The Backend Engine:** A powerful FastAPI Python server that handles heavy lifting like speaker diarization, audio transcription, feature extraction, and LLM-based argument scoring.
2. **The Android App (`Debate_v2`):** A sleek frontend built in Android Studio, providing an intuitive interface for users to join debate sessions, record audio, and view real-time scoreboards and summaries.

## 📱 Android app preview

![UI mockup showing the home, group debate, results, and post idea screens](images/AI_Debate_Analyzer_UI_Showcase.png)

## ✨ Key Features

- 🎧 **Speaker Diarization:** Automatically detects *who* is speaking and *when* using `pyannote.audio`.
- 📝 **Accurate Transcription:** Converts speech to text quickly and locally using `faster-whisper`.
- 🧠 **AI Debate Judge:** Utilizes local LLMs (like `Mistral` or `Phi-3` via Ollama) to evaluate arguments, extract features, and objectively determine a winner.
- 📱 **Mobile Frontend:** A user-friendly Android app for seamless session management.
- ☁️ **Cloud Synchronization:** Uses Firebase/Firestore to sync historical debate data, transcripts, and scoreboards.

## 🏗️ System architecture

### Debate analysis workflow

![The Android app uploads call audio and metadata to FastAPI. The AI pipeline transcribes and scores the debate, then Firestore stores the results for the app to display.](images/Diagram.png)

### System block diagram

[![Conceptual diagram connecting the mobile app, chat service, Firebase, speaker diarization, and debate analysis](images/DBT%20block%20diagram.png)](images/DBT%20block%20diagram.png)

[Open the full-size block diagram](images/DBT%20block%20diagram.png)

## Technology stack

### Backend (`/backend`)
- **Framework:** FastAPI / Uvicorn
- **AI/ML Libraries:** PyTorch, Hugging Face Hub, Transformers
- **Audio Processing:** PyAV through faster-whisper
- **Transcription/Diarization:** Faster-Whisper, Pyannote.audio
- **Database:** Firebase Admin SDK (Firestore)

### Frontend (`/Debate_v2`)
- **Platform:** Android (Java, XML, Material 3)
- **Real-Time Comm:** Agora Token Server integration
- **Database:** Firebase Cloud Firestore

---

## Local setup

Run these commands from the repository root in PowerShell. Use Python 3.11, Android Studio with SDK 36, Node.js 20 or later for the token service, and Ollama. The speech pipeline decodes audio with PyAV.

### Analysis API

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r backend/requirements.txt
ollama pull phi3:mini
```

1. Put your Firebase Admin credentials in `backend/serviceAccountKey.json`. Enable Firestore and email/password authentication in the same Firebase project as the app.
2. Copy `backend/.env.example` to `backend/.env` if you do not have one. Set `HF_AUTH_TOKEN` and accept access conditions for the pyannote speaker-diarization-3.1 and segmentation-3.0 models.
3. Start Ollama locally. The judge uses `phi3:mini` on port 11434. Speech and sentiment models download on first use.
4. Start the API from the repository root.

```powershell
.\.venv\Scripts\python.exe -m uvicorn backend.main:app --host 127.0.0.1 --port 8000
```

Open [the API documentation](http://127.0.0.1:8000/docs) to inspect the endpoints. Uploads, transcripts and job files stay under `backend/data`. The API uses one audio worker per server process to limit model memory. A completed result remains available at `/analyze/result/{job_id}` if its Firestore history write fails.

### Android app

Open `Debate_v2` in Android Studio and put the Firebase Android configuration in `Debate_v2/app/google-services.json`. Keep the existing SDK path in `Debate_v2/local.properties`. You can override these settings there or through environment variables before rebuilding.

| Setting | Default or purpose |
| --- | --- |
| `DEBATE_API_URL` | `http://10.0.2.2:8000` on the Android emulator |
| `AGORA_TOKEN_URL` | `http://10.0.2.2:3000` on the Android emulator |
| `AGORA_APP_ID` | Public Agora app ID for token-based video calls. Match the token service. |
| `MAPS_API_KEY` | Optional Maps SDK for Android key. Without it, explore and post ideas in list mode. |

For a USB-connected device, use `adb reverse tcp:8000 tcp:8000` and `adb reverse tcp:3000 tcp:3000` and set the URLs to `http://127.0.0.1:8000` and `http://127.0.0.1:3000`. Rebuild after changing settings.

### Agora token service

Set `AGORA_APP_ID` and `AGORA_APP_CERTIFICATE` in the server process environment. Rotate the certificate previously committed to the repository. Keep the certificate off the Android device and out of source control.

```powershell
cd Debate_v2/agora-token-server
npm ci
npm start
```

This service issues tokens for direct video calls. The separate group voice and legacy video activities still use their original public Agora project IDs and join without a token. Those paths need compatible Agora project settings.

### Verification

From the repository root with the dependencies installed, run the following commands. The connected tests require a running test emulator.

```powershell
.\.venv\Scripts\python.exe -m unittest discover -v
node --test Debate_v2/agora-token-server/server.test.js
cd Debate_v2
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
.\gradlew.bat connectedDebugAndroidTest
```

For a local transcription smoke test, run `python -m backend.test_transcription path/to/file.wav` from the root with the virtual environment active.

### Limitations

- Keep the API and token server on a trusted development machine. The endpoints have no caller authentication. Add authentication and transport protection before public deployment.
- Group audio is recorded and uploaded for analysis. The mixed track does not provide verified speaker identities. The system estimates participant names from word count, turn count and join order.
- When the judge is unavailable, the report flags fallback scores and declares no winner. The model verdict can differ from the numeric ranking.
- The payment screen simulates a posting fee. It does not charge a payment method.

## 📄 License
This project is open-source. Please ensure compliance with the licenses of the underlying ML models and libraries used (e.g., Pyannote, Faster-Whisper, Llama/Mistral).
