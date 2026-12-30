import contextlib
import io
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import wave

import voice_clone


@patch.dict(os.environ, DASHSCOPE_WORKSPACE="ws-example", DASHSCOPE_API_KEY="testkey",
            VOLCENGINE_API_KEY="testkey")
class VoiceCloneTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.recording = Path(folder.name) / "sample.wav"
        with wave.open(str(self.recording), "wb") as wav:
            wav.setparams((1, 2, 24000, 0, "NONE", "not compressed"))
            wav.writeframes(bytes(480))
        self.output = io.StringIO()
        self.enterContext(contextlib.redirect_stdout(self.output))
        self.enterContext(contextlib.redirect_stderr(self.output))
        self.post = self.enterContext(patch("voice_clone.post"))

    def test_requires_authorization_and_valid_audio_before_upload(self):
        args = ["aliyun", "create", "demo", "--wav", str(self.recording)]
        with self.assertRaises(SystemExit):
            voice_clone.main(args)
        self.recording.write_bytes(b"not a WAV")
        with self.assertRaises(SystemExit):
            voice_clone.main(args + ["--authorized"])
        self.post.assert_not_called()

    def test_aliyun_submit_and_query(self):
        name = "cosyvoice-v3-flash-demo-123"
        self.post.return_value = {"output": {"voice_id": name}}
        voice_clone.main(["aliyun", "create", "demo", "--wav", str(self.recording), "--authorized"])
        host, _, headers, body = self.post.call_args.args
        self.assertEqual(host, "ws-example.cn-beijing.maas.aliyuncs.com")
        self.assertEqual(headers["Authorization"], "Bearer testkey")
        self.assertEqual(body["input"]["target_model"], "cosyvoice-v3-flash")
        self.assertTrue(body["input"]["audio"].startswith("data:audio/wav;base64,"))
        self.assertEqual(json.loads(self.output.getvalue())["voiceName"], name)
        self.post.return_value = {"output": {"status": "OK"}}
        self.assertEqual(voice_clone.aliyun(name, None)["status"], "OK")
        self.assertEqual(self.post.call_args.args[3]["input"], {"action": "query_voice", "voice_id": name})

    def test_volcengine_training_query_and_unexpected_slot(self):
        with self.assertRaises(ValueError):
            voice_clone.volcengine("custom_speaker_id", "data")
        self.post.assert_not_called()
        self.post.return_value = {"speaker_id": "S_Test01", "status": 1}
        voice_clone.main(["volcengine", "create", "S_Test01", "--wav", str(self.recording), "--authorized"])
        host, path, headers, body = self.post.call_args.args
        self.assertEqual(host, "openspeech.bytedance.com")
        self.assertEqual(path, "/api/v3/tts/voice_clone")
        self.assertEqual(headers["X-Api-Key"], "testkey")
        self.assertEqual(body["audio"]["format"], "wav")
        self.assertNotIn("testkey", self.output.getvalue())
        self.post.return_value = {"speaker_id": "S_Test01", "status": 2}
        self.assertEqual(voice_clone.volcengine("S_Test01", None)["status"], 2)
        self.assertEqual(self.post.call_args.args[1], "/api/v3/tts/get_voice")
        self.assertNotIn("audio", self.post.call_args.args[3])
        with self.assertRaises(ValueError):
            voice_clone.volcengine("S_Other", None)
