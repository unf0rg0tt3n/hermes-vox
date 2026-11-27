package com.dkict.hermesvox

import java.io.File
import java.util.Properties
import java.util.UUID

/** App-private, crash-safe records. One immutable audio/transcript/model association per capture. */
class CorrectionStore(private val root: File) {
 companion object { const val MAX_AGE = 7 * 24 * 60 * 60 * 1000L }
 data class Sample(val id: String, val original: String, val corrected: String, val model: String,
                   val profile: String, val created: Long, val state: String)
 init { root.mkdirs() }
 @Synchronized fun list(): List<Sample> = root.listFiles().orEmpty().filter { it.extension == "properties" }.mapNotNull { f ->
  try { val p = Properties().apply { f.inputStream().use { load(it) } }
   Sample(f.nameWithoutExtension, p.getProperty("original"), p.getProperty("corrected"), p.getProperty("model"),
    p.getProperty("profile"), p.getProperty("created").toLong(), p.getProperty("state"))
  } catch (_: Exception) { null }
 }.sortedByDescending { it.created }
 private fun write(s: Sample) {
  val p = Properties().apply {
   setProperty("original", s.original); setProperty("corrected", s.corrected); setProperty("model", s.model)
   setProperty("profile", s.profile); setProperty("created", s.created.toString()); setProperty("state", s.state)
  }
  val tmp = File(root, "${s.id}.tmp")
  java.io.FileOutputStream(tmp).use { p.store(it, null); it.fd.sync() }
  check(tmp.renameTo(File(root, "${s.id}.properties")))
 }
 @Synchronized fun capture(pcm: ByteArray, original: String, model: String, profile: String,
                           optIn: Boolean, ownSpeech: Boolean, now: Long = System.currentTimeMillis()): String? {
  cleanup(now)
  if (!optIn || !ownSpeech || profile.isBlank() || original.isBlank() || pcm.size !in 3200..960000 || pcm.size % 2 != 0) return null
  // Do not evict pinned submissions when full; fail closed instead.
  if (list().size >= 100 || root.walkTopDown().filter { it.isFile }.sumOf { it.length() } + pcm.size > 96_000_000) return null
  val id = UUID.randomUUID().toString().replace("-", "")
  File(root, "$id.pcm").outputStream().use { it.write(pcm) }
  write(Sample(id, original, original, model, profile, now, "draft"))
  return id
 }
 @Synchronized fun queue(id: String, corrected: String) {
  require(corrected.isNotBlank() && corrected.length <= 2000)
  val s = list().single { it.id == id }
  // Never change the payload after first submit; safe for lost HTTP responses/retries.
  if (s.state == "draft") write(s.copy(corrected = corrected.trim(), state = "queued"))
 }
 @Synchronized fun acknowledged(id: String) { list().find { it.id == id }?.let { write(it.copy(state = "submitted")) } }
 @Synchronized fun complete(id: String) { File(root, "$id.properties").delete(); File(root, "$id.pcm").delete() }
 fun audio(id: String): File { require(id.matches(Regex("[a-f0-9]{32}"))); return File(root, "$id.pcm") }
 @Synchronized fun cleanup(now: Long = System.currentTimeMillis()) {
  list().filter { it.state == "draft" && now - it.created >= MAX_AGE }.forEach { complete(it.id) }
  root.listFiles().orEmpty().filter { it.extension in listOf("pcm", "tmp") &&
   !File(root, "${it.nameWithoutExtension}.properties").exists() && now-it.lastModified() >= MAX_AGE }.forEach { it.delete() }
 }
}
