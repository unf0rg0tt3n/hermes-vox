package com.dkict.hermesvox
import org.junit.Assert.*
import org.junit.Test
class SseReaderTest {
 @Test fun handlesCommentsCrLfMultilineAndFinalFrame() {
  val found = mutableListOf<Pair<String,String>>()
  SseReader.read(": heartbeat\r\nevent: assistant.delta\r\ndata: one\r\ndata: two\r\n\r\nevent: done\ndata: {}\n\n".reader().buffered()) { event, data -> found.add(event to data) }
  assertEquals(listOf("assistant.delta" to "one\ntwo", "done" to "{}"), found)
 }
}
