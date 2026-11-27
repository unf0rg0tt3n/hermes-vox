package com.dkict.hermesvox

data class HistoryMessage(val role: String, val content: String)

class ConversationHistory {
 private data class Turn(val role: String, val text: StringBuilder)
 private val turns = mutableListOf<Turn>()
 private var activeAssistant: Turn? = null

 fun addUser(message: String) {
  val clean = message.trim()
  if (clean.isEmpty()) return
  turns += Turn("Jij", StringBuilder(clean))
  activeAssistant = null
 }

 fun appendAssistantDelta(delta: String) {
  if (delta.isEmpty()) return
  val current = activeAssistant ?: Turn("Hermes", StringBuilder()).also {
   turns += it
   activeAssistant = it
  }
  current.text.append(delta)
 }

 fun completeAssistant(content: String) {
  if (content.isEmpty()) return
  val current = activeAssistant ?: Turn("Hermes", StringBuilder()).also {
   turns += it
   activeAssistant = it
  }
  current.text.clear()
  current.text.append(content)
  activeAssistant = null
 }

 fun restore(messages: List<HistoryMessage>) {
  clear()
  messages.forEach {
   if (it.content.isNotBlank() && (it.role == "user" || it.role == "assistant"))
    turns += Turn(if (it.role == "user") "Jij" else "Hermes", StringBuilder(it.content))
  }
 }

 fun clear() {
  turns.clear()
  activeAssistant = null
 }

 fun displayTurns(): List<HistoryMessage> =
  turns.map { HistoryMessage(it.role, ConversationFormat.cleanDisplay(it.text.toString())) }

 fun render(): String =
  displayTurns().joinToString("\n\n") { "${it.role}:\n${it.content}" }
}
