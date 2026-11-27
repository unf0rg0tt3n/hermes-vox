package com.dkict.hermesvox

import org.junit.Assert.*
import org.junit.Test

class CaptureSessionTest {
 @Test fun rejectsCallbacksAfterCancellationOrNewCapture() {
  val session = CaptureSession()
  val first = session.start()
  assertEquals("hallo", session.accept(first, "hallo"))
  session.cancel()
  assertNull(session.accept(first, "oud"))
  val second = session.start()
  assertNull(session.accept(first, "verouderd"))
  assertEquals("nieuwe tekst", session.accept(second, "nieuwe tekst"))
  assertEquals("nieuwe tekst volgende zin", session.accept(second, "volgende zin"))
 }
}
