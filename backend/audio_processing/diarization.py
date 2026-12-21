import logging
import os
import json
import torch
from backend.audio_processing.audio import SAMPLE_RATE, load_audio
from pyannote.audio import Pipeline


# -------------------------------------------------
# LAZY PIPELINE LOADER
# -------------------------------------------------

_pipeline = None


def _get_pipeline():
    """
    Load pyannote speaker-diarization-3.1 on first call.
    Requires HF_AUTH_TOKEN env variable.
    """
    global _pipeline

    if _pipeline is not None:
        return _pipeline

    hf_token = os.environ.get("HF_AUTH_TOKEN")

    if not hf_token:
        raise RuntimeError(
            "HF_AUTH_TOKEN environment variable is required. "
            "Get your token from https://huggingface.co/settings/tokens "
            "and accept the model license at "
            "https://huggingface.co/pyannote/speaker-diarization-3.1"
        )

    logging.info("Loading pyannote speaker-diarization-3.1 ...")
    logging.info("   (Note: First run will download ~1.5GB of models. This may take several minutes.)")

    _pipeline = Pipeline.from_pretrained(
        "pyannote/speaker-diarization-3.1",
        use_auth_token=hf_token
    )

    # Use GPU if available, otherwise CPU
    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    _pipeline = _pipeline.to(device)

    device_name = "GPU (CUDA)" if torch.cuda.is_available() else "CPU"
    logging.info(f"Diarization pipeline loaded on {device_name}")

    return _pipeline


# -------------------------------------------------
def run_diarization(
    audio_path: str,
    output_path: str,
    num_speakers: int = None, *, samples=None
):
    """
    Run real speaker diarization using pyannote/speaker-diarization-3.1.

    Args:
        audio_path:    Path to the audio file
        output_path:   Path to save diarization JSON output
        num_speakers:  Optional hint for expected number of speakers.
                       If None, pyannote detects automatically.

    Returns:
        List of diarization segments: [{speaker, start, end}, ...]
    """

    if not os.path.exists(audio_path):
        raise FileNotFoundError(f"Audio file not found: {audio_path}")

    os.makedirs(os.path.dirname(output_path) or ".", exist_ok=True)

    if samples is None:
        samples = load_audio(audio_path)
    waveform = torch.from_numpy(samples).unsqueeze(0)

    # Run pyannote diarization
    pipeline = _get_pipeline()

    logging.info("Running speaker diarization ...")

    # Build pipeline params
    params = {}
    if num_speakers is not None and num_speakers >= 2:
        params["num_speakers"] = num_speakers
        logging.info(f"   Speaker hint: expecting {num_speakers} speakers")

    diarization = pipeline({"waveform": waveform, "sample_rate": SAMPLE_RATE}, **params)

    # Convert pyannote output to our JSON format
    results = []

    for turn, _, speaker in diarization.itertracks(yield_label=True):
        results.append({
            "speaker": speaker,
            "start": round(turn.start, 2),
            "end": round(turn.end, 2)
        })

    # Merge consecutive segments from the same speaker
    merged = []

    for seg in results:
        if (
            merged
            and merged[-1]["speaker"] == seg["speaker"]
            and seg["start"] - merged[-1]["end"] < 0.5
        ):
            # Extend previous segment
            merged[-1]["end"] = seg["end"]
        else:
            merged.append(dict(seg))

    # Save output
    with open(output_path, "w") as f:
        json.dump(merged, f, indent=2)

    speaker_ids = set(seg["speaker"] for seg in merged)
    total_duration = sum(seg["end"] - seg["start"] for seg in merged)

    logging.info("Diarization complete")
    logging.info(f"   Speakers detected: {len(speaker_ids)} -> {sorted(speaker_ids)}")
    logging.info(f"   Total segments: {len(merged)}")
    logging.info(f"   Total speech: {round(total_duration, 1)}s")

    return merged
