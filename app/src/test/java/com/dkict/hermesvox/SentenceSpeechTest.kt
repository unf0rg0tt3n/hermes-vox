package com.dkict.hermesvox

import org.junit.Assert.*
import org.junit.Test

class SentenceSpeechTest {
 @Test fun boundsEvenUnpunctuatedDeltaAndCompletedOnlyText() {
  val speech = SentenceSpeech(12)
  assertEquals(listOf("abcdefghijkl", "mnopqrstuvwx"), speech.delta("abcdefghijklmnopqrstuvwxyz"))
  assertEquals(listOf("yz"), speech.completed("abcdefghijklmnopqrstuvwxyz"))
  val onlyFinal = SentenceSpeech(12).completed("abcdefghijklmnopqrstuvwxy")
  assertEquals(listOf("abcdefghijkl", "mnopqrstuvwx", "y"), onlyFinal)
 }
 @Test fun completedWithoutDeltasSpeaksWholeAnswer() {
  assertEquals(listOf("Alleen definitief."), SentenceSpeech(100).completed("Alleen definitief."))
 }
 @Test fun changedCompletedPrefixDoesNotReplayHeardText() {
  val speech = SentenceSpeech(100)
  speech.delta("Oud antwoord. Staart")
  assertEquals(listOf("Staart"), speech.completed("Ander antwoord. Nieuw"))
 }
 @Test fun repeatedCompletedSpeaksOnlyUnspokenTail() {
  val speech = SentenceSpeech(100)
  assertEquals(listOf("Eerste zin."), speech.delta("Eerste zin. Tweede"))
  assertEquals(listOf("Tweede zin."), speech.completed("Eerste zin. Tweede zin."))
  assertEquals(emptyList<String>(), speech.completed("Eerste zin. Tweede zin."))
 }
 @Test fun keepsDutchAbbreviationsDecimalsAndInitialsTogether() {
  val speech = SentenceSpeech(200)
  assertEquals(listOf("Dr. A. Jansen heeft bijv. 3.14 euro."), speech.delta("Dr. A. Jansen heeft bijv. 3.14 euro. Verder"))
 }
 @Test fun emitsFinishedSentenceBeforeRunCompletes() {
  val speech = SentenceSpeech(100)
  assertEquals(emptyList<String>(), speech.delta("Hallo"))
  assertEquals(listOf("Hallo wereld."), speech.delta(" wereld. Volgende"))
 }
}
