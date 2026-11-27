package com.dkict.hermesvox

import org.junit.Assert.*
import org.junit.Test

class VoiceMatchDiagnosticsTest {
 @Test fun diagnosticsAreWiredThroughLiveGrammarGate() {
  val root = java.io.File(requireNotNull(System.getProperty("user.dir")))
  val source = java.io.File(root, "src/main/java/com/dkict/hermesvox/MainActivity.kt").readText()
  val engine = java.io.File(root, "src/main/java/com/dkict/hermesvox/LiveVoiceEngine.kt").readText()
  assertTrue(engine.contains("optInt(\"spk_frames\""))
  assertTrue(source.contains("decision.diagnostic(frames)"))
  assertTrue(source.contains("status.text = decision.feedback"))
 }
 @Test fun decisionRetainsThresholdAndRejectsInvalidInputs() {
  val profile = floatArrayOf(1f, 0f)
  assertTrue(VoiceMatch.evaluate(null, null).accepted)
  assertTrue(VoiceMatch.evaluate(profile, profile).accepted)
  assertEquals("different_speaker", VoiceMatch.evaluate(profile, floatArrayOf(0f, 1f)).reason)
  assertEquals("invalid_embedding", VoiceMatch.evaluate(profile, floatArrayOf(1f)).reason)
  assertEquals("invalid_embedding", VoiceMatch.evaluate(profile, floatArrayOf(Float.NaN, 0f)).reason)
  assertEquals(0.50f, VoiceMatch.DEFAULT_THRESHOLD)
  assertFalse(VoiceMatch.evaluate(profile, floatArrayOf(0.49f, 0.872f)).accepted)
 }

 @Test fun missingEmbeddingIsNotReportedAsDifferentSpeaker() {
  val decision = VoiceMatch.evaluate(floatArrayOf(1f, 0f), null)
  assertFalse(decision.accepted)
  assertEquals("missing_embedding", decision.reason)
  assertNull(decision.similarity)
  assertTrue(decision.feedback!!.contains("langer"))
  assertFalse(decision.diagnostic(42).contains("text"))
  assertEquals("reason=missing_embedding frames=42 similarity=unavailable", decision.diagnostic(42))
 }
}
