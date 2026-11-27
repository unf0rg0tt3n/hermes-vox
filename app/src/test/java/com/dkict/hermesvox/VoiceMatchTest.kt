package com.dkict.hermesvox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceMatchTest {
 @Test
 fun parsesSpeakerVectorFromVoskJson() {
  val vec = VoiceMatch.parseSpeakerVector("""{"text":"hermes","spk":[0.5, -0.5, 0.5, 0.5],"spk_frames":42}""")
  assertNotNull(vec)
  assertEquals(4, vec!!.size)
  assertEquals(0.5f, vec[0], 0.001f)
  assertEquals(-0.5f, vec[1], 0.001f)
 }

 @Test
 fun ignoresMissingOrEmptySpeakerVector() {
  assertNull(VoiceMatch.parseSpeakerVector("""{"text":"hermes"}"""))
  assertNull(VoiceMatch.parseSpeakerVector("""{"text":"hermes","spk":[]}"""))
  assertNull(VoiceMatch.parseSpeakerVector("not-json"))
 }

 @Test
 fun cosineSimilarityDistinguishesSameVsDifferentSpeaker() {
  val owner = floatArrayOf(1f, 0f, 0f, 0f)
  val owner2 = floatArrayOf(0.95f, 0.25f, 0f, 0f)
  val ttsVoice = floatArrayOf(0f, 1f, 0f, 0f)
  assertTrue(VoiceMatch.cosineSimilarity(owner, owner2) > 0.9f)
  assertEquals(0f, VoiceMatch.cosineSimilarity(owner, ttsVoice), 0.001f)
 }

 @Test
 fun averageProfileNormalizesMultipleSamples() {
  val profile = VoiceMatch.averageProfile(
   listOf(
    floatArrayOf(1f, 0f),
    floatArrayOf(1f, 0f),
    floatArrayOf(0f, 1f)
   )
  )
  assertNotNull(profile)
  val norm = kotlin.math.sqrt(profile!![0] * profile[0] + profile[1] * profile[1])
  assertEquals(1f, norm, 0.001f)
 }

 @Test
 fun matchesAllowsWhenUnenrolledAndFiltersWhenEnrolled() {
  val profile = floatArrayOf(1f, 0f, 0f)
  assertTrue(VoiceMatch.matches(null, null))
  assertTrue(VoiceMatch.matches(profile, floatArrayOf(0.9f, 0.1f, 0f)))
  assertFalse(VoiceMatch.matches(profile, floatArrayOf(0f, 1f, 0f)))
  assertFalse(VoiceMatch.matches(profile, null))
 }

 @Test
 fun roundTripsEncodedProfile() {
  val original = floatArrayOf(0.25f, -0.5f, 0.75f)
  val decoded = VoiceMatch.decode(VoiceMatch.encode(original))
  assertNotNull(decoded)
  assertEquals(3, decoded!!.size)
  assertEquals(0.25f, decoded[0], 0.0001f)
  assertEquals(-0.5f, decoded[1], 0.0001f)
  assertEquals(0.75f, decoded[2], 0.0001f)
 }
}
