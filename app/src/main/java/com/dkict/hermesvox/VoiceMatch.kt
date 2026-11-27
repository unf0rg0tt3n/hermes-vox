package com.dkict.hermesvox

import org.json.JSONObject
import kotlin.math.sqrt

object VoiceMatch {
 const val DEFAULT_THRESHOLD = 0.50f
 const val REQUIRED_SAMPLES = 3

 fun parseSpeakerVector(json: String): FloatArray? {
  val arr = try {
   JSONObject(json).optJSONArray("spk")
  } catch (_: Exception) {
   null
  } ?: return null
  if (arr.length() == 0) return null
  return FloatArray(arr.length()) { i -> arr.optDouble(i, 0.0).toFloat() }
 }

 fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
  if (a.isEmpty() || a.size != b.size) return 0f
  var dot = 0.0
  var normA = 0.0
  var normB = 0.0
  for (i in a.indices) {
   val x = a[i].toDouble()
   val y = b[i].toDouble()
   dot += x * y
   normA += x * x
   normB += y * y
  }
  val denom = sqrt(normA) * sqrt(normB)
  return if (denom <= 1e-9) 0f else (dot / denom).toFloat()
 }

 fun averageProfile(samples: List<FloatArray>): FloatArray? {
  val first = samples.firstOrNull { it.isNotEmpty() } ?: return null
  val sum = DoubleArray(first.size)
  var count = 0
  for (sample in samples) {
   if (sample.size != first.size) continue
   for (i in sample.indices) sum[i] += sample[i].toDouble()
   count++
  }
  if (count == 0) return null
  var norm = 0.0
  for (i in sum.indices) {
   sum[i] /= count
   norm += sum[i] * sum[i]
  }
  val mag = sqrt(norm)
  if (mag <= 1e-9) return null
  return FloatArray(sum.size) { i -> (sum[i] / mag).toFloat() }
 }

 fun matches(
  profile: FloatArray?,
  incoming: FloatArray?,
  threshold: Float = DEFAULT_THRESHOLD
 ): Boolean {
  return evaluate(profile, incoming, threshold).accepted
 }

 data class Decision(val accepted: Boolean, val reason: String, val similarity: Float? = null) {
  val feedback: String? get() = when (reason) {
   "missing_embedding" -> "Voice Match: te weinig steminformatie. Spreek langer door, bijvoorbeeld: Hé Hermes, ik wil iets vragen."
   "different_speaker" -> "Voice Match: stem niet bevestigd. Probeer opnieuw op normale spreekafstand."
   "invalid_embedding" -> "Voice Match: stemprofiel niet vergelijkbaar. Probeer opnieuw."
   else -> null
  }
  // Only these allowlisted fields may reach logcat; never include text or vectors.
  fun diagnostic(frames: Int?): String =
   "reason=$reason frames=${frames ?: "unavailable"} similarity=${similarity?.let { String.format(java.util.Locale.ROOT, "%.3f", it) } ?: "unavailable"}"
 }

 fun evaluate(profile: FloatArray?, incoming: FloatArray?, threshold: Float = DEFAULT_THRESHOLD): Decision {
  if (profile == null || profile.isEmpty()) return Decision(true, "unenrolled")
  if (incoming == null) return Decision(false, "missing_embedding")
  if (incoming.size != profile.size || profile.any { !it.isFinite() } || incoming.any { !it.isFinite() }) {
   return Decision(false, "invalid_embedding")
  }
  val similarity = cosineSimilarity(profile, incoming)
  return Decision(similarity >= threshold, if (similarity >= threshold) "matched" else "different_speaker", similarity)
 }

 fun encode(profile: FloatArray): String = profile.joinToString(",") { it.toString() }

 fun decode(raw: String?): FloatArray? {
  if (raw.isNullOrBlank()) return null
  val parts = raw.split(',').mapNotNull { it.trim().toFloatOrNull() }
  return if (parts.isEmpty()) null else parts.toFloatArray()
 }
}
