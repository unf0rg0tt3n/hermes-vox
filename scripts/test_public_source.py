"""Public-source regression gate; run with python3 scripts/test_public_source.py."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]

class PublicSourceTest(unittest.TestCase):
    def test_speech_prompt_and_enrollment_are_generic(self):
        source = ROOT / 'app/src/main/java/com/dkict/hermesvox'
        whisper = (source / 'WhisperClient.kt').read_text()
        activity = (source / 'MainActivity.kt').read_text()
        self.assertIn('"Hermes Vox."', whisper)
        self.assertNotIn('De ' + 'Polle', whisper + activity)
        self.assertIn('Hé Hermes, breng de verse peren en blauwe vijgen naar de bakker.', activity)

if __name__ == '__main__':
    unittest.main()
