package com.dkict.hermesvox

/** Main-thread-only generation fence and finalized utterance accumulator. */
class CaptureSession {
 private var generation = 0L
 private var active = false
 private var transcript = ""
 fun start(): Long { generation++; active = true; transcript = ""; return generation }
 fun cancel() { active = false; generation++ }
 fun accept(id: Long, text: String): String? {
  if (!active || id != generation) return null
  transcript = listOf(transcript, text.trim()).filter { it.isNotBlank() }.joinToString(" ")
  return transcript
 }
}
