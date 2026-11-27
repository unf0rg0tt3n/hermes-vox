package com.dkict.hermesvox

/** Local wake-phrase selection; does not change Voice Match verification. */
enum class WakePhrases(val storedValue: String, val label: String) {
 HERMES("hermes", "Hermes"), HE_HERMES("he_hermes", "Hé Hermes"), BOTH("both", "Hermes of Hé Hermes (beide)");

 companion object {
  const val PREF_KEY = "wake_phrases"
  fun fromStored(value: String?): WakePhrases = entries.firstOrNull { it.storedValue == value } ?: BOTH
 }

 fun grammarPhrases(): List<String> {
  val wake = when (this) {
   HERMES -> listOf("hermes")
   HE_HERMES -> listOf("hé hermes", "he hermes", "hey hermes")
   BOTH -> listOf("hermes", "hé hermes", "he hermes", "hey hermes")
  }
  return wake + listOf("stop", "wacht", "aanvulling", "pas aan", "[unk]")
 }

 fun grammarJson(): String = grammarPhrases().joinToString(",", "[", "]") { "\"$it\"" }
}
