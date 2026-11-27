package com.dkict.hermesvox

/** Pure per-answer buffer. All calls belong to the UI thread. */
class SentenceSpeech(private val maxLength: Int) {
 init { require(maxLength >= 2) }
 private var pending = ""
 private var received = ""
 private var consumed = 0
 private var finished = false
 fun completed(text: String): List<String> {
  if (finished) return emptyList()
  finished = true
  // A changed prefix cannot retract speech already heard: never replay it.
  val tail = if (text.startsWith(received.take(consumed))) text.drop(consumed) else pending
  pending = ""
  return tail.chunked(maxLength).map { it.trim() }.filter { it.isNotEmpty() }
 }
 fun delta(text: String): List<String> {
  if (finished) return emptyList()
  received += text
  pending += text
  val chunks = mutableListOf<String>()
  while (true) {
   val end = pending.indices.firstOrNull { i ->
    if (pending[i] !in ".!?" || i + 1 >= pending.length || !pending[i + 1].isWhitespace()) false
    else {
     val word = pending.substring(0, i + 1).substringAfterLast(' ').lowercase()
     pending[i] != '.' || (word !in setOf("dr.", "dhr.", "mevr.", "mr.", "prof.", "bijv.", "o.a.", "m.a.w.", "etc.", "nr.") && !Regex("[\\p{L}]\\.").matches(word))
    }
   }
   val length = if (end != null) minOf(end + 1, maxLength) else if (pending.length >= maxLength) maxLength else break
   chunks += pending.substring(0, length).trim()
   val rest = pending.substring(length).trimStart()
   consumed += pending.length - rest.length
   pending = rest
  }
  return chunks
 }
}
