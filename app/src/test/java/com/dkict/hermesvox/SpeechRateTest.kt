package com.dkict.hermesvox

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechRateTest {
 @Test
 fun clampsOutOfRangeRates() {
  assertEquals(0.75f, SpeechRate.clamp(0.1f), 0.001f)
  assertEquals(2.0f, SpeechRate.clamp(3.5f), 0.001f)
  assertEquals(1.25f, SpeechRate.clamp(1.25f), 0.001f)
 }

 @Test
 fun mapsProgressToRateAndBack() {
  assertEquals(0.75f, SpeechRate.fromProgress(0), 0.001f)
  assertEquals(1.15f, SpeechRate.fromProgress(8), 0.001f)
  assertEquals(2.0f, SpeechRate.fromProgress(SpeechRate.STEP_MAX), 0.001f)
  assertEquals(0, SpeechRate.toProgress(0.75f))
  assertEquals(8, SpeechRate.toProgress(1.15f))
  assertEquals(SpeechRate.STEP_MAX, SpeechRate.toProgress(2.0f))
 }

 @Test
 fun formatsDutchLabel() {
  assertEquals("Spreeksnelheid: 1,15x", SpeechRate.format(1.15f))
 }
}
