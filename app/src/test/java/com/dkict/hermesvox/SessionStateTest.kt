package com.dkict.hermesvox

import org.junit.Assert.*
import org.junit.Test

class SessionStateTest {
 @Test fun staleCallbacksCannotChangeSelectedSessionOrFinishNewOperation() {
  val state = SessionState()
  val old = state.begin(SessionState.Operation.RUN)!!
  assertTrue(state.updateId(old, "created"))
  assertFalse(state.select("other"))
  state.finish(old, true)
  assertTrue(state.select("other"))
  val load = state.begin(SessionState.Operation.HISTORY)!!
  assertFalse(state.updateId(old, "stale"))
  assertFalse(state.finish(old, true))
  assertTrue(state.accepts(load))
  assertEquals("other", state.id)
  state.finish(load, false)
  assertFalse(state.canSend)
  assertTrue(state.newConversation())
  assertEquals("", state.id)
  assertTrue(state.canSend)
 }
 @Test fun restorationBlocksSendAndSwitchUntilItSucceeds() {
  val state = SessionState("saved")
  assertFalse(state.canSend)
  val ticket = state.begin(SessionState.Operation.HISTORY)!!
  assertNull(state.begin(SessionState.Operation.RUN))
  assertFalse(state.newConversation())
  assertTrue(state.finish(ticket, true))
  assertTrue(state.canSend)
  assertEquals("saved", state.id)
 }
}
