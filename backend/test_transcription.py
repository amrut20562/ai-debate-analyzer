"""Manual smoke test. Run with python -m backend.test_transcription FILE."""

import argparse
import json
from pathlib import Path


def main():
    from backend.audio_processing.audio import load_audio
    from backend.audio_processing.transcription import _get_model

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("audio", type=Path)
    args = parser.parse_args()
    samples = load_audio(args.audio)
    segments, _ = _get_model().transcribe(samples, language="en", vad_filter=True)
    transcript = [
        {"start": round(s.start, 2), "end": round(s.end, 2), "text": s.text.strip()}
        for s in segments
    ]
    output = Path(__file__).parent / "data" / "transcripts" / "raw_transcript.json"
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(transcript, indent=2), encoding="utf-8")
    print(f"Saved {len(transcript)} segments to {output}")


if __name__ == "__main__":
    main()
