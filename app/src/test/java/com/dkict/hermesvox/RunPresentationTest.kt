package com.dkict.hermesvox
import org.junit.Assert.*
import org.junit.Test

class RunPresentationTest {
 @Test fun toolFailureStopsFurtherSpeechWithoutEndingRemoteRun() {
  val run = RunPresentation(100)
  run.start(0)
  assertEquals(listOf("Begonnen."), run.event("assistant.delta", "Begonnen. "))
  run.event("tool.failed", tool = "terminal")
  assertEquals(emptyList<String>(), run.event("assistant.delta", "Geprobeerd. "))
 }
 @Test fun multipleAssistantTurnsSpeakEachDeltaTailOnce() {
  val run = RunPresentation(100)
  run.start(0)
  run.event("assistant.delta", "Eerste staart")
  assertEquals(listOf("Eerste staart"), run.event("assistant.completed", "Eerste staart"))
  assertEquals(emptyList<String>(), run.event("assistant.completed", "Eerste staart"))
  run.event("tool.started", tool = "terminal")
  assertEquals(listOf("Tweede zin."), run.event("assistant.delta", "Tweede zin. Rest"))
  assertEquals(listOf("Rest"), run.event("assistant.completed", "Tweede zin. Rest"))
  assertEquals(emptyList<String>(), run.event("run.completed"))
 }
 @Test fun completionOnlyContentIsDisplayOnlyNeverSpeech() {
  val run = RunPresentation(100)
  run.start(0)
  assertEquals(emptyList<String>(), run.event("assistant.completed", "Niet uit delta"))
 }

 @Test fun streamsOnlyAssistantAndSuppressesUntilExplicitNextSend() {
  val run = RunPresentation(100)
  run.start(0)
  assertEquals(listOf("Eerste zin."), run.event("assistant.delta", "Eerste zin. Rest"))
  run.suppress() // Stop, mic, background and destroy all call the same fence.
  assertEquals(emptyList<String>(), run.event("assistant.completed", "Eerste zin. Rest klaar."))
  run.event("run.completed")
  assertEquals(emptyList<String>(), run.event("assistant.delta", "Laat bericht. "))
  run.start(9000)
  assertEquals(listOf("Nieuw antwoord."), run.event("assistant.delta", "Nieuw antwoord. "))
 }
 @Test fun approvalAndErrorsCannotBeUndoneByLaterRunCompleted() {
  for (event in listOf("approval.request", "run.failed", "run.cancelled", "error")) {
   val run = RunPresentation(100)
   run.start(0)
   assertEquals(emptyList<String>(), run.event(event, "Never read this"))
   run.event("run.completed")
   assertEquals(emptyList<String>(), run.event("assistant.completed", "No speech"))
  }
 }
 @Test fun runCompletionFlushesDeltaOnlyTailOnceAndFreezesElapsedOnTransportFinish() {
  val run = RunPresentation(100)
  run.start(1000)
  run.event("assistant.delta", "Zonder punt")
  assertEquals(listOf("Zonder punt"), run.event("run.completed"))
  assertEquals(emptyList<String>(), run.event("run.completed"))
  run.finish(4300)
  assertEquals("Gereed · 3 s", run.progress(9000))
 }
 @Test fun progressIsSeparateDutchTextWithElapsedSecondsAndNoToolPayload() {
  val run = RunPresentation(100)
  run.start(1000)
  assertEquals("Wachten op Hermes · 2 s", run.progress(3500))
  assertEquals(emptyList<String>(), run.event("tool.started", "secret tool output", "terminal"))
  assertEquals("Tool bezig: terminal · 3 s", run.progress(4000))
  run.event("tool.completed", "never speak", "terminal")
  assertEquals("Tool klaar: terminal · 4 s", run.progress(5000))
  run.event("tool.failed", "never speak", "terminal")
  assertEquals("Tool mislukt: terminal · 5 s", run.progress(6000))
 }
}
