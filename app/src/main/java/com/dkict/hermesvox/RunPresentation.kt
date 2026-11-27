package com.dkict.hermesvox

/** UI-thread state; tool payloads are never speech inputs. */
class RunPresentation(private val maxLength: Int) {
 private var started = 0L
 private var ended: Long? = null
 private var label = ""
 private var enabled = false
 private var terminal = false
 private var speech = SentenceSpeech(maxLength)
 private var turnClosed = false
 private val answer = StringBuilder()
 fun suppress() { enabled = false }
 fun finish(now: Long) { ended = now }
 fun start(now: Long) {
  started = now; ended = null; label = "Wachten op Hermes"
  enabled = true; terminal = false; turnClosed = false; speech = SentenceSpeech(maxLength); answer.clear()
 }
 fun progress(now: Long): String = "$label · ${(((ended ?: now) - started) / 1000).coerceAtLeast(0)} s"
 fun event(event: String, text: String = "", tool: String = ""): List<String> {
  if (terminal) return emptyList()
  val name = tool.filter { it.isLetterOrDigit() || it in "._- " }.take(48).ifBlank { "onbekend" }
  val chunks = when (event) {
   "assistant.delta" -> {
    if (turnClosed) { speech = SentenceSpeech(maxLength); answer.clear(); turnClosed = false }
    label = "Antwoord ontvangen"; answer.append(text); speech.delta(text)
   }
   "assistant.completed" -> { label = "Antwoord ontvangen"; turnClosed = true; speech.completed(answer.toString()) }
   "tool.started" -> { label = "Tool bezig: $name"; emptyList() }
   "tool.completed" -> { label = "Tool klaar: $name"; emptyList() }
   "tool.failed" -> { label = "Tool mislukt: $name"; suppress(); emptyList() }
   "approval.request" -> { label = "Goedkeuring vereist in Hermes"; suppress(); terminal = true; emptyList() }
   "run.failed", "run.cancelled", "error" -> { label = "Taak mislukt/gestopt; controleer Hermes"; suppress(); terminal = true; emptyList() }
   "run.completed" -> { label = "Gereed"; terminal = true; speech.completed(answer.toString()) }
   else -> emptyList()
  }
  return if (enabled) chunks else emptyList()
 }
}
