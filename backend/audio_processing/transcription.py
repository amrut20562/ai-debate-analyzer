import logging
import json
import os
from backend.audio_processing.audio import SAMPLE_RATE, load_audio


# -------------------------------------------------
# LAZY WHISPER MODEL LOADER
# -------------------------------------------------

_model = None


def _get_model():
    """
    Load faster-whisper model on first call (not at import time).
    """
    global _model

    if _model is not None:
        return _model

    from faster_whisper import WhisperModel

    logging.info("Loading Whisper medium model (CPU int8) ...")
    logging.info("   (Note: First run will download the ~1.5GB Whisper model.)")

    _model = WhisperModel(
        "medium",
        device="cpu",
        compute_type="int8"
    )

    logging.info("Whisper model loaded")

    return _model


# -------------------------------------------------
def transcribe_with_diarization(
    audio_path: str,
    diarization_path: str,
    output_path: str, *, samples=None
):
    """
    Transcribe audio using diarization segments.

    For each diarization segment, extracts the audio chunk,
    transcribes it with Whisper, and maps it to the speaker.

    Args:
        audio_path:       Path to the original audio file
        diarization_path: Path to diarization JSON output
        output_path:      Path to save the final transcript JSON

    Returns:
        List of transcript segments: [{speaker, text, start, end}, ...]
    """

    if not os.path.exists(audio_path):
        raise FileNotFoundError(f"Audio file not found: {audio_path}")

    if not os.path.exists(diarization_path):
        raise FileNotFoundError(
            f"Diarization file not found: {diarization_path}"
        )

    os.makedirs(os.path.dirname(output_path) or ".", exist_ok=True)

    # Load diarization segments
    with open(diarization_path, "r") as f:
        diarization = json.load(f)

    if not diarization:
        logging.info("No diarization segments found, returning empty transcript")
        with open(output_path, "w") as f:
            json.dump([], f)
        return []

    if samples is None:
        samples = load_audio(audio_path)
    model = _get_model()

    logging.info(f"Transcribing {len(diarization)} diarization segments ...")

    raw_transcript = []

    for i, segment in enumerate(diarization):
        start = max(0, round(segment["start"] * SAMPLE_RATE))
        end = min(len(samples), round(segment["end"] * SAMPLE_RATE))
        if end - start < SAMPLE_RATE // 2:
            continue

        segments, _ = model.transcribe(
            samples[start:end],
            language="en",
            beam_size=5,
            vad_filter=True,
            vad_parameters=dict(min_silence_duration_ms=500)
        )
        text = " ".join(seg.text for seg in segments).strip()

        # Skip empty transcriptions (no speech detected)
        if not text:
            continue

        raw_transcript.append({
            "speaker": segment["speaker"],
            "text": text,
            "start": round(segment["start"], 2),
            "end": round(segment["end"], 2)
        })

        # Progress logging every 5 segments
        if (i + 1) % 5 == 0 or (i + 1) == len(diarization):
            logging.info(f"   Transcribed {i + 1}/{len(diarization)} segments")

    # -------------------------------------------------
    # MERGE CONSECUTIVE SAME-SPEAKER SEGMENTS
    # -------------------------------------------------

    merged_transcript = []

    for seg in raw_transcript:
        if (
            merged_transcript
            and merged_transcript[-1]["speaker"] == seg["speaker"]
        ):
            # Merge text and extend end time
            merged_transcript[-1]["text"] += " " + seg["text"]
            merged_transcript[-1]["end"] = seg["end"]
        else:
            merged_transcript.append(dict(seg))

    # Save output
    with open(output_path, "w") as f:
        json.dump(merged_transcript, f, indent=2)

    total_words = sum(
        len(seg["text"].split()) for seg in merged_transcript
    )
    speakers = set(seg["speaker"] for seg in merged_transcript)

    logging.info("Transcription complete")
    logging.info(f"   Segments: {len(merged_transcript)}")
    logging.info(f"   Total words: {total_words}")
    logging.info(f"   Speakers: {sorted(speakers)}")

    return merged_transcript
