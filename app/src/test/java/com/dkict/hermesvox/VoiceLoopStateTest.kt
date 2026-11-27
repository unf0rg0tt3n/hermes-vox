package com.dkict.hermesvox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceLoopStateTest {
 @Test
 fun detectsWakeWordAndExtractsTrailingUtterance() {
  assertEquals("", VoiceLoopParser.extractAfterWakeWord("hermes"))
  assertEquals("", VoiceLoopParser.extractAfterWakeWord("  Hermes, "))
  assertEquals(
   "hoe laat is het",
   VoiceLoopParser.extractAfterWakeWord("hermes hoe laat is het")
  )
  assertNull(VoiceLoopParser.extractAfterWakeWord("hallo wereld"))
 }

 @Test
 fun detectsStopCommandDuringPlayback() {
  assertTrue(VoiceLoopParser.isStopCommand("stop"))
  assertTrue(VoiceLoopParser.isStopCommand("stop nu"))
  assertFalse(VoiceLoopParser.isStopCommand("stopcontact"))
  assertFalse(VoiceLoopParser.isStopCommand("hermes"))
 }

 @Test
 fun detectsInterruptCommandWithoutWakeWord() {
  assertTrue(VoiceLoopParser.isInterruptCommand("wacht"))
  assertTrue(VoiceLoopParser.isInterruptCommand("aanvulling"))
  assertTrue(VoiceLoopParser.isInterruptCommand("pas aan"))
  assertFalse(VoiceLoopParser.isInterruptCommand("hallo"))
 }

 @Test
 fun conversationStaysActiveAfterReplyAndTimesOutAfterIdleWindow() {
  val loop = VoiceLoopState(silenceTimeoutMs = 2000L, conversationIdleTimeoutMs = 15000L)
  loop.setHandsfreeEnabled(true)
  assertTrue(loop.onWakeSpeech("hermes wat is het weer", nowMs = 1000L))
  assertEquals("wat is het weer", loop.tick(3000L))
  assertTrue(loop.inConversation)

  loop.setSpeaking(true)
  assertEquals(VoiceLoopState.Mode.BARGE_IN_WATCH, loop.mode)
  loop.setSpeaking(false)
  assertEquals(VoiceLoopState.Mode.DICTATING, loop.mode)

  loop.onDictationFinal("en morgen", nowMs = 5000L)
  assertEquals("en morgen", loop.tick(7000L))
  assertTrue(loop.inConversation)

  // Idle for 15s while waiting in DICTATING with empty dictation -> returns to WAKE_STANDBY
  assertNull(loop.tick(23000L))
  assertEquals(VoiceLoopState.Mode.WAKE_STANDBY, loop.mode)
  assertFalse(loop.inConversation)
 }

 @Test
 fun bargeInInterruptWordOpensDictationAndStopExitsConversation() {
  val loop = VoiceLoopState(silenceTimeoutMs = 2000L, conversationIdleTimeoutMs = 15000L)
  loop.setHandsfreeEnabled(true)
  loop.onWakeSpeech("hermes hoi", nowMs = 1000L)
  loop.tick(3000L)
  loop.setSpeaking(true)

  assertEquals(
   VoiceLoopState.BargeAction.INTERRUPT_AND_LISTEN,
   loop.onBargeSpeech("aanvulling", nowMs = 4000L)
  )
  assertEquals(VoiceLoopState.Mode.DICTATING, loop.mode)
  assertTrue(loop.inConversation)

  loop.setSpeaking(true)
  assertEquals(VoiceLoopState.BargeAction.STOP_SPEECH, loop.onBargeSpeech("stop", nowMs = 5000L))
  assertFalse(loop.inConversation)
  assertEquals(VoiceLoopState.Mode.WAKE_STANDBY, loop.mode)
 }

 @Test
 fun unchangedRepeatedPartialsDoNotResetSilenceTimer() {
  val loop = VoiceLoopState(silenceTimeoutMs = 2000L, conversationIdleTimeoutMs = 15000L)
  loop.setHandsfreeEnabled(true)
  loop.onWakeSpeech("hermes", nowMs = 1000L)
  loop.onDictationPartial("hallo", nowMs = 1200L)
  loop.onDictationPartial("hallo", nowMs = 2500L)
  loop.onDictationPartial("hallo", nowMs = 3100L)
  assertEquals("hallo", loop.tick(3200L))
 }

 @Test
 fun serverRunKeepsBargeInWatchAndDoesNotExpireIdleTimeoutUntilOutputFinishes() {
  val loop = VoiceLoopState(silenceTimeoutMs = 2000L, conversationIdleTimeoutMs = 15000L)
  loop.setHandsfreeEnabled(true)
  loop.onWakeSpeech("hermes vertel een lang verhaal", nowMs = 1000L)
  assertEquals("vertel een lang verhaal", loop.tick(3000L))

  loop.setRunActive(true, nowMs = 3000L)
  assertEquals(VoiceLoopState.Mode.BARGE_IN_WATCH, loop.mode)
  // 25 seconds pass while server is still running -> must stay in conversation & BARGE_IN_WATCH
  assertNull(loop.tick(28000L))
  assertTrue(loop.inConversation)
  assertEquals(VoiceLoopState.Mode.BARGE_IN_WATCH, loop.mode)

  // Server finishes without TTS -> enters DICTATING and 15s idle window starts at 28000L
  loop.setRunActive(false, nowMs = 28000L)
  assertEquals(VoiceLoopState.Mode.DICTATING, loop.mode)
  assertNull(loop.tick(42000L))
  assertTrue(loop.inConversation)
  assertNull(loop.tick(43000L))
  assertFalse(loop.inConversation)
  assertEquals(VoiceLoopState.Mode.WAKE_STANDBY, loop.mode)
 }

 @Test
 fun interruptDuringActiveRunAndStopSpeechCleanupKeepsDictating() {
  val loop = VoiceLoopState(silenceTimeoutMs = 2000L, conversationIdleTimeoutMs = 15000L)
  loop.setHandsfreeEnabled(true)
  loop.onWakeSpeech("hermes start", nowMs = 1000L)
  loop.tick(3000L)
  loop.setRunActive(true, nowMs = 3000L)
  loop.setSpeaking(true, nowMs = 3500L)

  assertEquals(
   VoiceLoopState.BargeAction.INTERRUPT_AND_LISTEN,
   loop.onBargeSpeech("wacht", nowMs = 4000L)
  )
  assertEquals(VoiceLoopState.Mode.DICTATING, loop.mode)
  // Calling setSpeaking(false) during stopSpeech() while runActive is still true must NOT kick out of DICTATING
  loop.setSpeaking(false, nowMs = 4010L)
  assertEquals(VoiceLoopState.Mode.DICTATING, loop.mode)
 }

 @Test
 fun standaloneStopCommandMatchesOnlyPureStopPhrases() {
  assertTrue(VoiceLoopParser.isStandaloneStopCommand("stop"))
  assertTrue(VoiceLoopParser.isStandaloneStopCommand("  Stop nu. "))
  assertTrue(VoiceLoopParser.isStandaloneStopCommand("stop maar"))
  assertFalse(VoiceLoopParser.isStandaloneStopCommand("ik wil bij de volgende stop uitstappen"))
 }

 @Test
 fun transitionsFromWakeToDictatingAndAutoSubmitsAfterSilence() {
  val loop = VoiceLoopState(silenceTimeoutMs = 2000L)
  loop.setHandsfreeEnabled(true)
  assertEquals(VoiceLoopState.Mode.WAKE_STANDBY, loop.mode)

  val woke = loop.onWakeSpeech("hermes wat is het weer", nowMs = 1000L)
  assertTrue(woke)
  assertEquals(VoiceLoopState.Mode.DICTATING, loop.mode)
  assertEquals("wat is het weer", loop.currentDictation)

  // Not enough silence yet
  assertNull(loop.tick(2500L))
  // Enough silence (1000 + 2000 <= 3000) -> auto submit
  assertEquals("wat is het weer", loop.tick(3000L))
  assertEquals(VoiceLoopState.Mode.WAKE_STANDBY, loop.mode)
 }

 @Test
 fun doesNotAutoSubmitEmptyDictationAfterSilence() {
  val loop = VoiceLoopState(silenceTimeoutMs = 2000L)
  loop.setHandsfreeEnabled(true)
  loop.onWakeSpeech("hermes", nowMs = 1000L)
  assertEquals(VoiceLoopState.Mode.DICTATING, loop.mode)

  assertNull(loop.tick(3500L))
  assertEquals(VoiceLoopState.Mode.DICTATING, loop.mode)
 }

 @Test
 fun bargeInStopReturnsToWakeStandbyAndWakeStartsNewDictation() {
  val loop = VoiceLoopState(silenceTimeoutMs = 2000L)
  loop.setHandsfreeEnabled(true)
  loop.setSpeaking(true)
  assertEquals(VoiceLoopState.Mode.BARGE_IN_WATCH, loop.mode)

  assertEquals(VoiceLoopState.BargeAction.STOP_SPEECH, loop.onBargeSpeech("stop", nowMs = 5000L))
  loop.setSpeaking(false)
  assertEquals(VoiceLoopState.Mode.WAKE_STANDBY, loop.mode)

  loop.setSpeaking(true)
  assertEquals(
   VoiceLoopState.BargeAction.INTERRUPT_AND_LISTEN,
   loop.onBargeSpeech("hermes maak het korter", nowMs = 6000L)
  )
  assertEquals(VoiceLoopState.Mode.DICTATING, loop.mode)
  assertEquals("maak het korter", loop.currentDictation)
 }
}
