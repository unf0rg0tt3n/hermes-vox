package com.dkict.hermesvox

import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationHistoryTest {
 @Test fun replacesHistoryWithoutMergingNextStreamIntoOldAssistant() {
  val history = ConversationHistory()
  history.addUser("old")
  history.restore(listOf(HistoryMessage("user", "Hoi"), HistoryMessage("assistant", "Hallo"), HistoryMessage("tool", "hidden")))
  history.appendAssistantDelta("Nieuw")
  assertEquals("Jij:\nHoi\n\nHermes:\nHallo\n\nHermes:\nNieuw", history.render())
 }
 @Test fun preservesCompletedTurnWhenNextAssistantDeltaArrivesInSameRun() {
  val history = ConversationHistory()
  history.addUser("Vraag")
  history.appendAssistantDelta("Eerste")
  history.completeAssistant("Eerste antwoord")
  history.appendAssistantDelta("Tweede")
  history.completeAssistant("Tweede antwoord")
  assertEquals("Jij:\nVraag\n\nHermes:\nEerste antwoord\n\nHermes:\nTweede antwoord", history.render())
 }

 @Test
 fun appendsUserTurnAndStreamsAssistantReplyWithoutLosingPriorTurns() {
  val history = ConversationHistory()
  history.addUser("Hoe laat is het?")
  history.appendAssistantDelta("Het is ")
  history.appendAssistantDelta("twaalf uur.")
  history.completeAssistant("Het is twaalf uur.")
  history.addUser("En het weer?")
  history.appendAssistantDelta("Zonnig.")

  val rendered = history.render()
  assertEquals(
   "Jij:\nHoe laat is het?\n\nHermes:\nHet is twaalf uur.\n\nJij:\nEn het weer?\n\nHermes:\nZonnig.",
   rendered
  )
 }

 @Test
 fun replacesActiveAssistantTurnOnCompletedWithoutDuplicating() {
  val history = ConversationHistory()
  history.addUser("Ping")
  history.appendAssistantDelta("Po")
  history.completeAssistant("Pong")
  assertEquals("Jij:\nPing\n\nHermes:\nPong", history.render())
 }

 @Test
 fun clearsAllTurns() {
  val history = ConversationHistory()
  history.addUser("Test")
  history.clear()
  assertEquals("", history.render())
 }

 @Test
 fun exposesFormattedTurnsForBubbleRendering() {
  val history = ConversationHistory()
  history.addUser("Hoi")
  history.appendAssistantDelta("**Hallo** `wereld`")
  val items = history.displayTurns()
  assertEquals(2, items.size)
  assertEquals(HistoryMessage("Jij", "Hoi"), items[0])
  assertEquals(HistoryMessage("Hermes", "Hallo wereld"), items[1])
 }
}
