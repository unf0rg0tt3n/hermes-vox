package com.dkict.hermesvox

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFocusPolicyTest {
 @Test
 fun holdsFocusOnlyDuringActiveListeningDictationOrSpeech() {
  assertFalse(AudioFocusPolicy.shouldHold(listening = false, mode = VoiceLoopState.Mode.IDLE, speaking = false))
  assertFalse(AudioFocusPolicy.shouldHold(listening = false, mode = VoiceLoopState.Mode.WAKE_STANDBY, speaking = false))

  assertTrue(AudioFocusPolicy.shouldHold(listening = true, mode = VoiceLoopState.Mode.IDLE, speaking = false))
  assertTrue(AudioFocusPolicy.shouldHold(listening = false, mode = VoiceLoopState.Mode.DICTATING, speaking = false))
  assertTrue(AudioFocusPolicy.shouldHold(listening = false, mode = VoiceLoopState.Mode.BARGE_IN_WATCH, speaking = true))
  assertFalse(AudioFocusPolicy.shouldHold(listening = false, mode = VoiceLoopState.Mode.BARGE_IN_WATCH, speaking = false))
 }
}
