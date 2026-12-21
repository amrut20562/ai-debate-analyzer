"""Decode once for both speech models using the FFmpeg libraries bundled with PyAV."""

SAMPLE_RATE = 16000


def load_audio(path):
    from faster_whisper.audio import decode_audio

    samples = decode_audio(str(path), sampling_rate=SAMPLE_RATE)
    if not samples.size:
        raise ValueError("The audio file contains no samples.")
    peak = max(abs(samples.min()), abs(samples.max()))
    if peak:
        samples *= 0.98855 / peak  # Match the previous -0.1 dB normalization.
    return samples
