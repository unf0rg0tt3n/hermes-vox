package com.dkict.hermesvox

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class CorrectionStoreTest {
 @Test fun retentionBoundaryAndPinSurviveRestart() {
  val dir = Files.createTempDirectory("corrections").toFile()
  val s = CorrectionStore(dir)
  val id = s.capture(ByteArray(3200), "peren", "whisper-small", "profile", true, true, 1000)!!
  s.cleanup(1000 + CorrectionStore.MAX_AGE - 1)
  assertEquals(1, s.list().size)
  s.queue(id, "veren")
  CorrectionStore(dir).cleanup(1000 + CorrectionStore.MAX_AGE)
  assertEquals("queued", CorrectionStore(dir).list().single().state)
  s.complete(id)
  assertEquals(0, s.list().size)
  val other = s.capture(ByteArray(3200), "een", "vosk", "profile", true, true, 1000)!!
  s.cleanup(1000 + CorrectionStore.MAX_AGE)
  assertFalse(s.list().any { it.id == other })
  dir.deleteRecursively()
 }
 @Test fun optInProfileOwnSpeechAndBoundedAudio() {
  val dir = Files.createTempDirectory("corrections").toFile()
  val s = CorrectionStore(dir)
  assertNull(s.capture(ByteArray(3200), "a", "m", "", true, true))
  assertNull(s.capture(ByteArray(3200), "a", "m", "p", false, true))
  assertNull(s.capture(ByteArray(3200), "a", "m", "p", true, false))
  assertNull(s.capture(ByteArray(960002), "a", "m", "p", true, true))
  dir.deleteRecursively()
 }
}
