package com.dkict.hermesvox

import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationFormatTest {
 @Test
 fun stripsMarkdownMarkersWhilePreservingReadableStructure() {
  val raw = """
   ### Status
   De **Hermes-server** draait op `192.0.2.10`.
   Bekijk [de PR](https://github.com/example/hermes-vox/pull/2).
  """.trimIndent()

  val cleaned = ConversationFormat.cleanDisplay(raw)
  assertEquals(
   "Status\nDe Hermes-server draait op 192.0.2.10.\nBekijk de PR (https://github.com/example/hermes-vox/pull/2).",
   cleaned
  )
 }

 @Test
 fun stripsCodeFencesAndKeepsContent() {
  val raw = "Voorbeeld:\n```bash\necho hallo\n```"
  assertEquals("Voorbeeld:\necho hallo", ConversationFormat.cleanDisplay(raw))
 }

 @Test
 fun keepsPlainDutchTextUnchanged() {
  val raw = "Het is nu 14:30 uur, buiten is het 8 graden."
  assertEquals(raw, ConversationFormat.cleanDisplay(raw))
 }
}
