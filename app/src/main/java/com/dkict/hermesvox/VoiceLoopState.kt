package com.dkict.hermesvox

object VoiceLoopParser {
 private val wakeWordRegex = Regex("(?i)^(?:(?:hé|he|hey)\\s+)?hermes(?=$|[\\s,.:;!?])[,.:;!?\\s]*")
 private val stopWordRegex = Regex("(?i)\\bstop\\b")
 private val standaloneStopRegex = Regex("(?i)^\\s*stop(?:\\s+(?:nu|maar|het\\s+gesprek))?\\s*[.!?]*\\s*$")
 private val interruptWordRegex = Regex("(?i)\\b(wacht|aanvulling|pas\\s+aan)\\b")

 fun extractAfterWakeWord(text: String, selection: WakePhrases = WakePhrases.BOTH): String? {
  val clean = text.trim()
  if (clean.isEmpty()) return null
  val match = wakeWordRegex.find(clean) ?: return null
  val prefixed = !match.value.startsWith("hermes", ignoreCase = true)
  if (prefixed && selection == WakePhrases.HERMES || !prefixed && selection == WakePhrases.HE_HERMES) return null
  return clean.substring(match.range.last + 1).trim()
 }

 fun isStopCommand(text: String): Boolean =
  stopWordRegex.containsMatchIn(text.trim())

 fun isStandaloneStopCommand(text: String): Boolean =
  standaloneStopRegex.matches(text)

 fun isInterruptCommand(text: String): Boolean =
  interruptWordRegex.containsMatchIn(text.trim())
}

class VoiceLoopState(
 private val silenceTimeoutMs: Long = 2000L,
 private val conversationIdleTimeoutMs: Long = 45000L
) {
 enum class Mode { IDLE, WAKE_STANDBY, DICTATING, BARGE_IN_WATCH }
 enum class BargeAction { NONE, STOP_SPEECH, INTERRUPT_AND_LISTEN }

 var wakePhrases: WakePhrases = WakePhrases.BOTH

 var mode: Mode = Mode.IDLE
  private set
 var handsfreeEnabled: Boolean = false
  private set
 var inConversation: Boolean = false
  private set
 var currentDictation: String = ""
  private set

 private var speaking: Boolean = false
 private var runActive: Boolean = false
 private var lastSpeechAtMs: Long = 0L
 private var conversationIdleSinceMs: Long = 0L
 private val committedSegments = mutableListOf<String>()
 private var partialSegment: String = ""

 private fun outputOrRunActive(): Boolean = speaking || runActive

 fun setHandsfreeEnabled(enabled: Boolean) {
  handsfreeEnabled = enabled
  if (!enabled) {
   resetDictation()
   inConversation = false
   runActive = false
   conversationIdleSinceMs = 0L
   mode = Mode.IDLE
  } else if (mode == Mode.IDLE) {
   mode = if (outputOrRunActive()) Mode.BARGE_IN_WATCH else Mode.WAKE_STANDBY
  }
 }

 fun setSpeaking(active: Boolean, nowMs: Long = 0L) {
  speaking = active
  updateBusyState(nowMs, enteredActive = active)
 }

 fun setRunActive(active: Boolean, nowMs: Long = 0L) {
  runActive = active
  updateBusyState(nowMs, enteredActive = active)
 }

 private fun updateBusyState(nowMs: Long, enteredActive: Boolean) {
  if (!handsfreeEnabled) return
  if (outputOrRunActive()) {
   if (enteredActive || mode != Mode.DICTATING) {
    mode = Mode.BARGE_IN_WATCH
    conversationIdleSinceMs = 0L
   }
  } else if (mode == Mode.BARGE_IN_WATCH) {
   if (inConversation) {
    resetDictation()
    conversationIdleSinceMs = nowMs
    mode = Mode.DICTATING
   } else {
    mode = Mode.WAKE_STANDBY
   }
  }
 }

 fun onWakeSpeech(text: String, nowMs: Long): Boolean {
  if (!handsfreeEnabled || (mode != Mode.WAKE_STANDBY && mode != Mode.BARGE_IN_WATCH)) return false
  val trailing = VoiceLoopParser.extractAfterWakeWord(text, wakePhrases) ?: return false
  inConversation = true
  startDictation(trailing, nowMs)
  return true
 }

 fun onBargeSpeech(text: String, nowMs: Long): BargeAction {
  if (!handsfreeEnabled || mode != Mode.BARGE_IN_WATCH) return BargeAction.NONE
  val trailing = VoiceLoopParser.extractAfterWakeWord(text, wakePhrases)
  if (trailing != null) {
   speaking = false
   inConversation = true
   startDictation(trailing, nowMs)
   return BargeAction.INTERRUPT_AND_LISTEN
  }
  if (VoiceLoopParser.isStopCommand(text)) {
   speaking = false
   runActive = false
   inConversation = false
   conversationIdleSinceMs = 0L
   mode = Mode.WAKE_STANDBY
   return BargeAction.STOP_SPEECH
  }
  if (inConversation && VoiceLoopParser.isInterruptCommand(text)) {
   speaking = false
   startDictation("", nowMs)
   return BargeAction.INTERRUPT_AND_LISTEN
  }
  return BargeAction.NONE
 }

 fun onDictationPartial(text: String, nowMs: Long) {
  if (mode != Mode.DICTATING) return
  val clean = text.trim()
  if (clean.isNotEmpty() && clean != partialSegment) {
   partialSegment = clean
   lastSpeechAtMs = nowMs
   conversationIdleSinceMs = 0L
   rebuildDictation()
  }
 }

 fun onDictationFinal(text: String, nowMs: Long) {
  if (mode != Mode.DICTATING) return
  val clean = text.trim()
  partialSegment = ""
  if (clean.isNotEmpty()) {
   committedSegments += clean
   lastSpeechAtMs = nowMs
   conversationIdleSinceMs = 0L
   rebuildDictation()
  }
 }

 fun remainingIdleSeconds(nowMs: Long): Int? {
  if (!handsfreeEnabled || !inConversation || mode != Mode.DICTATING || currentDictation.isNotBlank() || conversationIdleSinceMs <= 0L) return null
  return ((conversationIdleTimeoutMs - (nowMs - conversationIdleSinceMs)).coerceAtLeast(0L) / 1000L).toInt()
 }

 fun tick(nowMs: Long): String? {
  if (!handsfreeEnabled) return null
  if (mode == Mode.BARGE_IN_WATCH || outputOrRunActive()) return null
  if (currentDictation.isBlank()) {
   if (inConversation) {
    if (conversationIdleSinceMs == 0L) {
     conversationIdleSinceMs = nowMs
    } else if (nowMs - conversationIdleSinceMs >= conversationIdleTimeoutMs) {
     inConversation = false
     conversationIdleSinceMs = 0L
     mode = Mode.WAKE_STANDBY
    }
   }
   return null
  }
  if (mode != Mode.DICTATING) return null
  if (nowMs - lastSpeechAtMs < silenceTimeoutMs) return null
  val payload = currentDictation.trim()
  resetDictation()
  if (outputOrRunActive()) {
   mode = Mode.BARGE_IN_WATCH
   conversationIdleSinceMs = 0L
  } else {
   mode = Mode.WAKE_STANDBY
   conversationIdleSinceMs = if (inConversation) nowMs else 0L
  }
  return payload
 }

 fun stopConversation() {
  resetDictation()
  speaking = false
  runActive = false
  inConversation = false
  conversationIdleSinceMs = 0L
  mode = if (handsfreeEnabled) Mode.WAKE_STANDBY else Mode.IDLE
 }

 fun cancelDictation() {
  resetDictation()
  conversationIdleSinceMs = 0L
  mode = when {
   !handsfreeEnabled -> Mode.IDLE
   outputOrRunActive() -> Mode.BARGE_IN_WATCH
   inConversation -> Mode.DICTATING
   else -> Mode.WAKE_STANDBY
  }
 }

 private fun startDictation(initialText: String, nowMs: Long) {
  resetDictation()
  if (initialText.isNotEmpty()) committedSegments += initialText
  lastSpeechAtMs = nowMs
  conversationIdleSinceMs = nowMs
  rebuildDictation()
  mode = Mode.DICTATING
 }

 private fun resetDictation() {
  committedSegments.clear()
  partialSegment = ""
  currentDictation = ""
 }

 private fun rebuildDictation() {
  val all = if (partialSegment.isEmpty()) committedSegments else committedSegments + partialSegment
  currentDictation = all.joinToString(" ").trim()
 }
}
