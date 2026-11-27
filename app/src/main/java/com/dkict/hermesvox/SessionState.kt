package com.dkict.hermesvox

/** Main-thread owned gate: one operation, no switch during a run/load, stale tickets ignored. */
class SessionState(initialId: String = "") {
 enum class Operation { HISTORY, LIST, RUN }
 var id = initialId
  private set
 private var ready = initialId.isBlank()
 private var generation = 0L
 private var operation: Operation? = null
 val busy get() = operation != null
 val canSend get() = ready && !busy
 fun begin(kind: Operation): Long? {
  if (busy || (kind == Operation.RUN && !ready)) return null
  operation = kind
  return ++generation
 }
 fun accepts(ticket: Long) = busy && generation == ticket
 fun finish(ticket: Long, success: Boolean): Boolean {
  if (!accepts(ticket)) return false
  if (operation == Operation.HISTORY) ready = success
  operation = null
  return true
 }
 fun select(sessionId: String): Boolean {
  if (busy) return false
  id = sessionId; ready = sessionId.isBlank(); generation++
  return true
 }
 fun updateId(ticket: Long, sessionId: String): Boolean {
  if (!accepts(ticket)) return false
  id = sessionId
  return true
 }
 fun newConversation(): Boolean {
  if (busy) return false
  id = ""; ready = true; generation++
  return true
 }
}
