package com.dkict.hermesvox

object ConversationFormat {
 private val fenceRegex = Regex("(?m)^```[^\\n]*\\n?")
 private val headingRegex = Regex("(?m)^#{1,6}\\s+")
 private val linkRegex = Regex("\\[([^\\]]+)]\\(([^)]+)\\)")
 private val boldRegex = Regex("\\*\\*(.+?)\\*\\*|__(.+?)__")
 private val inlineCodeRegex = Regex("`([^`]+)`")

 fun cleanDisplay(raw: String): String {
  if (raw.isEmpty()) return raw
  var out = raw.replace("\r\n", "\n")
  out = fenceRegex.replace(out, "")
  out = headingRegex.replace(out, "")
  out = linkRegex.replace(out) { "${it.groupValues[1]} (${it.groupValues[2]})" }
  out = boldRegex.replace(out) { it.groupValues[1].ifEmpty { it.groupValues[2] } }
  out = inlineCodeRegex.replace(out) { it.groupValues[1] }
  return out.trimEnd()
 }
}
