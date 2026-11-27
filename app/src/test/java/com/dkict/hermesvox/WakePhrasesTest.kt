package com.dkict.hermesvox

import org.junit.Assert.*
import org.junit.Test

class WakePhrasesTest {
 @Test fun settingsPersistSelectionAndWireSameConfigToParserAndEngine() {
  assertEquals(WakePhrases.BOTH, WakePhrases.fromStored(null))
  assertEquals(WakePhrases.BOTH, WakePhrases.fromStored("invalid"))
  for (selection in WakePhrases.entries) {
   assertEquals(selection, WakePhrases.fromStored(selection.storedValue))
  }
  val source = java.io.File("src/main/java/com/dkict/hermesvox/MainActivity.kt").readText()
  val speechMenu = source.substringAfter("settingsTarget = category(\"Spraak en afspelen\")").substringBefore("settingsTarget = category(\"Voice Match\")")
  assertTrue(speechMenu.contains("Wakewoorden"))
  assertTrue(speechMenu.contains("WakePhrases.entries"))
  assertTrue(speechMenu.contains("putString(WakePhrases.PREF_KEY, selection.storedValue)"))
  assertTrue(speechMenu.contains("voiceLoop.wakePhrases = selection"))
  assertTrue(speechMenu.contains("liveEngine?.setWakePhrases(selection)"))
  assertTrue(source.contains("voiceLoop.wakePhrases = WakePhrases.fromStored(prefs.getString(WakePhrases.PREF_KEY, null))"))
  assertTrue(source.contains("it.setWakePhrases(voiceLoop.wakePhrases)"))
  assertTrue(source.contains("VoiceMatch.evaluate(voiceProfile, spk)"))
  assertTrue(source.contains("if (!decision.accepted)"))
 }

 @Test fun voskGrammarUsesOnlySelectedWakeAliasesAndKeepsCommands() {
  val commands = listOf("stop", "wacht", "aanvulling", "pas aan", "[unk]")
  assertEquals(listOf("hermes") + commands, WakePhrases.HERMES.grammarPhrases())
  assertEquals(listOf("hé hermes", "he hermes", "hey hermes") + commands, WakePhrases.HE_HERMES.grammarPhrases())
  assertEquals(listOf("hermes", "hé hermes", "he hermes", "hey hermes") + commands, WakePhrases.BOTH.grammarPhrases())
  assertEquals("[\"hermes\",\"stop\",\"wacht\",\"aanvulling\",\"pas aan\",\"[unk]\"]", WakePhrases.HERMES.grammarJson())
  val engine = java.io.File("src/main/java/com/dkict/hermesvox/LiveVoiceEngine.kt").readText()
  assertTrue(engine.contains("appliedWakePhrases.grammarJson()"))
  assertTrue(engine.contains("setWakePhrases"))
  assertTrue(engine.contains("setGrammar("))
 }

 @Test fun selectionControlsStandbyAndBargeInWithoutLosingPayloadOrStop() {
  val loop = VoiceLoopState()
  loop.wakePhrases = WakePhrases.HE_HERMES
  loop.setHandsfreeEnabled(true)
  assertFalse(loop.onWakeSpeech("hermes", 1))
  assertTrue(loop.onWakeSpeech("hey hermes, vervolg", 2))
  assertEquals("vervolg", loop.currentDictation)
  loop.setSpeaking(true)
  assertEquals(VoiceLoopState.BargeAction.NONE, loop.onBargeSpeech("hermes", 3))
  assertEquals(VoiceLoopState.BargeAction.INTERRUPT_AND_LISTEN, loop.onBargeSpeech("he hermes, aanvulling hier", 4))
  assertEquals("aanvulling hier", loop.currentDictation)
  loop.setSpeaking(true)
  assertEquals(VoiceLoopState.BargeAction.STOP_SPEECH, loop.onBargeSpeech("stop", 5))
  loop.wakePhrases = WakePhrases.HERMES
  assertFalse(loop.onWakeSpeech("hé hermes", 6))
  assertTrue(loop.onWakeSpeech("hermes", 7))
  loop.setSpeaking(true)
  assertEquals(VoiceLoopState.BargeAction.INTERRUPT_AND_LISTEN, loop.onBargeSpeech("aanvulling", 8))
 }

 @Test fun wakeMustStartAtExactPhraseBoundary() {
  for (phrase in listOf("Hermes", "Hé Hermes", "he hermes", "hey hermes")) {
   assertEquals("hoe laat?", VoiceLoopParser.extractAfterWakeWord("  $phrase, hoe laat?"))
  }
  for (text in listOf("superhermes", "hermesachtig", "ik bespreek hermes", "heyhermes", "he hermesachtig")) {
   assertNull(text, VoiceLoopParser.extractAfterWakeWord(text))
  }
 }
}
