import unittest
from probe_catalog import eligible, has_audio_and_video
class Gate(unittest.TestCase):
    def test_hd(self):
        self.assertTrue(eligible([{"codec_type":"video","width":1280,"height":720,"field_order":"progressive"},{"codec_type":"audio","tags":{"language":"eng"}}],"EN"))
    def test_missing_audio(self):
        self.assertFalse(eligible([{"codec_type":"video","width":1280,"height":720,"field_order":"progressive"}],"EN"))
    def test_wrong_language(self):
        self.assertFalse(eligible([{"codec_type":"video","width":1280,"height":720,"field_order":"progressive"},{"codec_type":"audio","tags":{"language":"spa"}}],"EN"))
    def test_unknown_language(self):
        self.assertFalse(eligible([{"codec_type":"video","width":1280,"height":720,"field_order":"progressive"},{"codec_type":"audio"}],"EN"))


class PlaybackGate(unittest.TestCase):
    def test_audio_and_video_without_declared_language(self):
        self.assertTrue(has_audio_and_video([
            {"codec_type": "video", "width": 1280, "height": 720},
            {"codec_type": "audio", "tags": {"language": "und"}},
        ]))
        self.assertFalse(has_audio_and_video([{"codec_type": "video"}]))


if __name__ == "__main__":
    unittest.main()
