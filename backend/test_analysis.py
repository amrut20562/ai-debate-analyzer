import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from backend.debate_analysis.scoring import decide_winner, score_speakers
from backend.debate_analysis.summary import generate_summary
from backend.audio_processing.transcription import transcribe_with_diarization


class AnalysisTests(unittest.TestCase):
    def test_no_speech(self):
        summary = generate_summary(None, {}, {}, [])
        self.assertEqual(summary["metadata"]["debate_duration_seconds"], 0)

    @patch("backend.debate_analysis.summary.analyze_sentiment", return_value=("Neutral", 0.5))
    def test_audio_duration(self, _):
        transcript = [{"speaker": "A", "text": "hello", "start": 1, "end": 3.5}]
        summary = generate_summary("A", {}, {}, transcript)
        self.assertEqual(summary["metadata"]["debate_duration_seconds"], 3.5)

    @patch("backend.debate_analysis.scoring.evaluate_debate")
    def test_ignore_unknown_speakers(self, evaluate):
        evaluate.return_value = {"winner": "ghost", "speakers": {"ghost": {"logic": 10}}}
        scores, judge = score_speakers({"A": {}}, [{"speaker": "A", "text": "test"}])
        self.assertEqual(list(scores), ["A"])
        self.assertNotEqual(decide_winner(scores, judge), "ghost")

    @patch("backend.debate_analysis.scoring.evaluate_debate")
    def test_bad_metrics(self, evaluate):
        evaluate.return_value = {"speakers": {"A": {"logic": "NaN"}, "B": None}}
        scores, _ = score_speakers({"A": {}, "B": {}}, [{"speaker": "A", "text": "test"}])
        self.assertEqual(scores, {"A": 50, "B": 50})

    @patch("backend.audio_processing.transcription._get_model")
    def test_transcription_uses_memory(self, get_model):
        import wave
        from types import SimpleNamespace
        model = get_model.return_value
        model.transcribe.return_value = ([SimpleNamespace(text="test")], None)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder)
            wav = path / "test.wav"
            with wave.open(str(wav), "wb") as audio:
                audio.setparams((1, 2, 16000, 0, "NONE", ""))
                audio.writeframes(bytes(64000))
            segments = path / "segments.json"
            segments.write_text(json.dumps([
                {"speaker": "A", "start": 0, "end": 1},
                {"speaker": "A", "start": 1, "end": 2},
            ]))
            result = transcribe_with_diarization(str(wav), str(segments), str(path / "out.json"))
            self.assertEqual(result[0]["text"], "test test")
            self.assertEqual(model.transcribe.call_count, 2)
            for call in model.transcribe.call_args_list:
                self.assertFalse(isinstance(call.args[0], str))


    @patch("backend.debate_analysis.ai_judge.urllib.request.urlopen", side_effect=OSError("offline"))
    def test_offline_judge_has_no_winner(self, _):
        with self.assertLogs(level="WARNING"):
            scores, judge = score_speakers({"A": {}}, [{"speaker": "A", "text": "example"}])
        self.assertEqual(scores, {"A": 50})
        self.assertIsNone(decide_winner(scores, judge))
        self.assertIsNone(judge["winner"])
