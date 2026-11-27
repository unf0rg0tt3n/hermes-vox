package com.dkict.hermesvox

object AudioFocusPolicy {
 fun shouldHold(listening: Boolean, mode: VoiceLoopState.Mode, speaking: Boolean): Boolean =
  listening || mode == VoiceLoopState.Mode.DICTATING || speaking
}
