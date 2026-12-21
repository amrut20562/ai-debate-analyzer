import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

from fastapi.testclient import TestClient
from backend.main import app
from backend.api import routes


class ApiTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.folder = Path(directory.name)
        settings = patch.multiple(routes, JOBS_DIR=directory.name, UPLOAD_DIR=directory.name,
                                  TRANSCRIPT_DIR=directory.name)
        settings.start()
        self.addCleanup(settings.stop)
        self.client = TestClient(app)
        self.addCleanup(self.client.close)

    def upload(self, metadata, audio=b"audio"):
        return self.client.post("/analyze/debate", files={
            "audio": ("call.wav", audio), "metadata": ("call.json", metadata)
        })

    def test_input_errors_do_not_queue_work(self):
        with patch.object(routes, "run_debate_job") as worker:
            self.assertEqual(self.upload("not json").status_code, 422)
            self.assertEqual(self.upload('{"participants":[{}]}').status_code, 422)
            self.assertEqual(self.upload("{}", b"").status_code, 422)
            worker.assert_not_called()
        self.assertFalse(list(self.folder.iterdir()))

    def test_poll_silent_call_after_history_write_fails(self):
        speaker = {"firebaseUid": "member", "agoraUid": 10, "joinedAt": 1}
        metadata = json.dumps({"ideaId": "debate", "participants": [speaker]})
        # Isolate only the external models and Firebase, leaving the actual worker and job files.
        diarization = Mock()
        transcription = Mock()
        transcription.transcribe_with_diarization.return_value = []
        with patch.dict("sys.modules", {
            "backend.audio_processing.diarization": diarization,
            "backend.audio_processing.transcription": transcription,
        }), patch.object(routes, "load_audio") as decode, patch.object(
            routes, "get_firestore", side_effect=OSError("offline")
        ), self.assertLogs(routes.log, level="ERROR"):
            job = self.upload(metadata).json()
        decode.assert_called_once()
        self.assertEqual(job["status"], "queued")
        status = self.client.get("/analyze/result/" + job["job_id"]).json()
        self.assertEqual(status["status"], "done")
        self.assertIsNone(status["result"]["winner"]["firebaseUid"])
        self.assertEqual(status["result"]["scores"], {"member": 0.0})
        self.assertEqual(status["result"]["summary"]["metadata"]["total_segments"], 0)

    @patch.object(routes, "get_firestore")
    @patch("backend.debate_analysis.summary.analyze_sentiment", return_value=("Neutral", 0.5))
    @patch("backend.debate_analysis.scoring.evaluate_debate")
    def test_chat_winner_and_sorted_scores(self, evaluate, sentiment, firestore):
        idea = firestore.return_value.collection.return_value.document.return_value
        idea.get.return_value.to_dict.return_value = {"title": "Transit"}
        messages = []
        for uid in ("Ada", "Ben"):
            doc = Mock()
            doc.to_dict.return_value = {"firebaseUid": uid, "username": uid, "message": "Example"}
            messages.append(doc)
        idea.collection.return_value.order_by.return_value.stream.return_value = messages
        evaluate.return_value = {"winner": "Ada", "speakers": {"Ada": {"logic": 6}, "Ben": {"logic": 7}}}
        response = self.client.post("/analyze/groupchat", json={"ideaId": "topic"}).json()
        self.assertEqual(response["status"], "done")
        result = response["result"]
        self.assertEqual(result["winner"]["username"], "Ada")
        self.assertEqual(result["participants"][0]["username"], "Ben")
        self.assertEqual(result["summary"]["winner"], result["summary"]["ai_judge"]["winner"])


    def test_mapping_uses_join_order_but_keeps_silent_members_unassigned(self):
        first, second, third = ({"joinedAt": value} for value in (1, 2, 3))
        lines = [{"speaker": "A", "text": "yes"}, {"speaker": "B", "text": "a longer reply"}]
        mapping = routes.map_speakers_to_participants(lines, [third, second, first])
        self.assertEqual(mapping, {"B": first, "A": second})
