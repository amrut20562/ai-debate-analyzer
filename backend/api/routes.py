import shutil
import os
import json
import uuid
import logging
from threading import Lock
from pathlib import Path
from datetime import datetime
import firebase_admin
from firebase_admin import credentials, firestore
from fastapi import APIRouter, BackgroundTasks, Body, File, HTTPException, UploadFile
from backend.audio_processing.audio import load_audio

_audio_lock = Lock()
_firebase_lock = Lock()
log = logging.getLogger(__name__)


router = APIRouter(prefix="/analyze", tags=["Debate Analysis"])

# =====================================================
# Directories
# =====================================================

BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

UPLOAD_DIR = os.path.join(BASE_DIR, "data", "uploads")
TRANSCRIPT_DIR = os.path.join(BASE_DIR, "data", "transcripts")
JOBS_DIR = os.path.join(BASE_DIR, "data", "jobs")

os.makedirs(UPLOAD_DIR, exist_ok=True)
os.makedirs(TRANSCRIPT_DIR, exist_ok=True)
os.makedirs(JOBS_DIR, exist_ok=True)

# =====================================================
# Background job worker
# =====================================================
def get_firestore():
    with _firebase_lock:
        try:
            firebase_admin.get_app()
        except ValueError:
            key = os.path.join(BASE_DIR, "serviceAccountKey.json")
            firebase_admin.initialize_app(credentials.Certificate(key))
    return firestore.client()


def write_json(path, value):
    # A poll must see either the old status or the new one, never partial JSON.
    temporary = path + ".tmp"
    with open(temporary, "w", encoding="utf-8") as stream:
        json.dump(value, stream, allow_nan=False)
    os.replace(temporary, path)


def valid_id(value):
    return isinstance(value, str) and bool(value.strip()) and "/" not in value


def map_speakers_to_participants(transcript, participants):
    """Estimate identity from speech volume and join order. This is not voice recognition."""
    dominance = {}
    for segment in transcript:
        speaker = segment["speaker"]
        # Original weights: one point per word, two per turn, plus 0.2 per word for duration.
        dominance[speaker] = dominance.get(speaker, 0) + 6 * len(segment["text"].split()) + 10

    ranked = sorted(dominance, key=dominance.get, reverse=True)
    joined = sorted(participants, key=lambda person: person["joinedAt"])
    return dict(zip(ranked, joined))


def run_debate_job(job_id: str, audio_path: str, metadata_path: str):
    # Keep memory bounded and avoid loading the same model twice on concurrent uploads.
    with _audio_lock:
        _process_audio(job_id, audio_path, metadata_path)


def _process_audio(job_id, audio_path, metadata_path):
    job_file = os.path.join(JOBS_DIR, f"{job_id}.json")
    result_file = os.path.join(JOBS_DIR, f"{job_id}_result.json")
    try:
        write_json(job_file, {"status": "processing"})
        with open(metadata_path, encoding="utf-8") as f:
            meta = json.load(f)

        # lazy imports (heavy)
        from backend.audio_processing.diarization import run_diarization
        from backend.audio_processing.transcription import transcribe_with_diarization
        from backend.debate_analysis.feature_extraction import extract_features
        from backend.debate_analysis.scoring import score_speakers, decide_winner
        from backend.debate_analysis.summary import generate_summary

        diarization_path = os.path.join(
            TRANSCRIPT_DIR, f"{job_id}_diarization.json"
        )

        transcript_path = os.path.join(
            TRANSCRIPT_DIR, f"{job_id}_transcript.json"
        )

        num_speakers = len(meta.get("participants", []))
        samples = load_audio(audio_path)
        run_diarization(
            audio_path, diarization_path,
            num_speakers=num_speakers if num_speakers >= 2 else None, samples=samples
        )

        transcript = transcribe_with_diarization(
            audio_path, diarization_path, transcript_path, samples=samples
        )

        features = extract_features(transcript)

        del samples

        scores, ai_result = score_speakers(features, transcript)

        winner_speaker = decide_winner(scores, ai_result)

        # 🔥 MAP speakers → Firebase users
        speaker_map = map_speakers_to_participants(
            transcript,
            meta.get("participants", [])
        )

        winner_user = speaker_map.get(winner_speaker)

        winner_label = (winner_user["firebaseUid"] if winner_user else winner_speaker)

        summary = generate_summary(
            winner_label,
            scores,
            features,
            transcript,
            {k: v["firebaseUid"] for k, v in speaker_map.items()},
            ai_result
        )

        participants = meta.get("participants", [])
        user_scores = {p["firebaseUid"]: 0.0 for p in participants}
        user_scores.update({
            speaker_map[key]["firebaseUid"]: score
            for key, score in scores.items() if key in speaker_map
        })
        scoreboard = [
            {"firebaseUid": p["firebaseUid"], "agoraUid": p["agoraUid"],
             "score": user_scores[p["firebaseUid"]]}
            for p in participants
        ]
        scoreboard.sort(key=lambda entry: entry["score"], reverse=True)
        winner_uid = winner_user["firebaseUid"] if winner_user else None
        winner_agora = winner_user["agoraUid"] if winner_user else None
        idea_id = meta.get("ideaId")
        result = {
            "idea": {"id": idea_id, "title": meta.get("ideaTitle"),
                     "description": meta.get("ideaDescription")},
            "participants": participants,
            "winner": {"speaker": winner_speaker, "firebaseUid": winner_uid,
                       "agoraUid": winner_agora},
            "scores": user_scores,
            "summary": summary,
            "transcript": transcript,
            "ui": {"winnerFirebaseUid": winner_uid, "winnerAgoraUid": winner_agora,
                   "scoreboard": scoreboard}
        }
        write_json(result_file, result)
        write_json(job_file, {"status": "done"})
    except Exception:
        log.exception("Audio analysis failed for %s", job_id)
        write_json(job_file, {"status": "error", "message": "Audio analysis failed. Check the server log."})
        return

    # History synchronization cannot invalidate a completed local result.
    if idea_id:
        try:
            history = get_firestore().collection("ideas").document(idea_id)
            history.collection("groupCalls").document("history").collection("calls").document(job_id).set({
                "jobId": job_id,
                "createdAt": meta.get("startedAt", firestore.SERVER_TIMESTAMP),
                "endedAt": firestore.SERVER_TIMESTAMP,
                "winnerFirebaseUid": winner_uid,
                "winnerAgoraUid": winner_agora,
                "participants": participants,
                "scores": user_scores,
                "summary": summary,
                "winnerSpeaker": winner_speaker,
                "resultReady": True,
            })
        except Exception:
            log.exception("History sync failed for %s", job_id)


@router.post("/debate")
def analyze_debate(
    background_tasks: BackgroundTasks,
    audio: UploadFile = File(...),
    metadata: UploadFile = File(...)
):
    # FastAPI runs synchronous handlers in a worker, keeping file I/O off the event loop.
    try:
        raw = metadata.file.read(1024 * 1024 + 1)
        if len(raw) > 1024 * 1024:
            raise HTTPException(413, "Metadata exceeds 1 MiB")
        meta = json.loads(raw)
        json.dumps(meta, allow_nan=False)
    except (ValueError, UnicodeError):
        raise HTTPException(422, "Invalid metadata JSON")
    if not isinstance(meta, dict) or ("ideaId" in meta and not valid_id(meta["ideaId"])):
        raise HTTPException(422, "Invalid debate metadata")
    participants = meta.get("participants", [])
    if not isinstance(participants, list) or any(
        not isinstance(p, dict) or not valid_id(p.get("firebaseUid"))
        or not isinstance(p.get("joinedAt"), (int, float)) or "agoraUid" not in p
        for p in participants
    ):
        raise HTTPException(422, "Invalid participant information")
    if not audio.file.read(1):
        raise HTTPException(422, "Empty audio file")
    audio.file.seek(0)
    job_id = str(uuid.uuid4())
    suffix = Path(audio.filename or "").suffix.lower()
    if suffix not in {".wav", ".mp3", ".flac", ".m4a", ".ogg", ".webm"}:
        suffix = ".audio"
    audio_path = os.path.join(UPLOAD_DIR, job_id + suffix)
    metadata_path = os.path.join(UPLOAD_DIR, job_id + "_metadata.json")
    write_json(metadata_path, meta)
    with open(audio_path, "wb") as stream:
        shutil.copyfileobj(audio.file, stream)
    write_json(os.path.join(JOBS_DIR, job_id + ".json"),
               {"status": "queued", "created_at": datetime.utcnow().isoformat()})
    background_tasks.add_task(run_debate_job, job_id, audio_path, metadata_path)
    return {"job_id": job_id, "status": "queued"}


@router.post("/groupchat")
def analyze_groupchat(payload: dict = Body(...)):
    idea_id = payload.get("ideaId")
    if not valid_id(idea_id):
        return {"status": "error", "message": "Choose a debate first."}

    idea = get_firestore().collection("ideas").document(idea_id)
    document = idea.get()
    if not document.exists:
        return {"status": "error", "message": "Debate not found."}

    transcript = []
    participants = {}
    for doc in idea.collection("messages").order_by("timestamp").stream():
        data = doc.to_dict()
        uid = data.get("firebaseUid")
        text = data.get("message")
        if valid_id(uid) and isinstance(text, str) and text.strip():
            transcript.append({"speaker": uid, "text": text.strip()})
            participants[uid] = data.get("username") or "Participant"

    if not transcript:
        return {"status": "error", "message": "Send a message before requesting analysis."}

    from backend.debate_analysis.feature_extraction import extract_features
    from backend.debate_analysis.scoring import score_speakers, decide_winner
    from backend.debate_analysis.summary import generate_summary

    features = extract_features(transcript)
    scores, ai_result = score_speakers(features, transcript)
    winner = decide_winner(scores, ai_result)
    summary = generate_summary(winner, scores, features, transcript, ai_result=ai_result)
    result = {
        "idea": {"id": idea_id, "title": document.to_dict().get("title", "Debate")},
        "winner": {"firebaseUid": winner, "username": participants.get(winner, "No verdict")},
        "participants": [
            {"firebaseUid": uid, "username": participants[uid], "score": scores[uid]}
            for uid in sorted(scores, key=scores.get, reverse=True)
        ],
        "summary": summary
    }
    idea.collection("debateResults").document("latest").set(result)
    return {"status": "done", "result": result}


@router.get("/result/{job_id}")
def get_result(job_id: uuid.UUID):
    job_file = os.path.join(JOBS_DIR, f"{job_id}.json")
    result_file = os.path.join(JOBS_DIR, f"{job_id}_result.json")

    if not os.path.exists(job_file):
        return {"status": "not_found"}

    with open(job_file) as f:
        job = json.load(f)

    if job["status"] == "done" and os.path.exists(result_file):
        with open(result_file) as f:
            return {
                "status": "done",
                "result": json.load(f)
            }

    return job
