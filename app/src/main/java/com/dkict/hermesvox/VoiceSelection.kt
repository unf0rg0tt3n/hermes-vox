package com.dkict.hermesvox

data class VoiceOption(
	val name: String,
	val language: String,
	val country: String,
	val networkRequired: Boolean
)

object VoiceSelection {
	const val TEST_SENTENCE = "Dit is een test van de lokale Nederlandse stem op Hermes Vox."

	fun testSentence(language: AppLanguage): String = language.testSentence

	fun filterAndSort(
		voices: List<VoiceOption>,
		language: AppLanguage = AppLanguage.NL
	): List<VoiceOption> {
		return when (language) {
			AppLanguage.PAP -> emptyList()
			AppLanguage.EN -> {
				voices.filter { !it.networkRequired && it.language.equals("en", ignoreCase = true) }
					.sortedWith(compareBy<VoiceOption>(
						{
							when (it.country.uppercase()) {
								"US" -> 0
								"GB" -> 1
								else -> 2
							}
						},
						{ it.name }
					))
			}
			AppLanguage.NL -> {
				voices.filter { !it.networkRequired && it.language.equals("nl", ignoreCase = true) }
					.sortedWith(compareBy<VoiceOption>(
						{
							when (it.country.uppercase()) {
								"NL" -> 0
								"BE" -> 1
								else -> 2
							}
						},
						{ it.name }
					))
			}
		}
	}

	fun pick(voices: List<VoiceOption>, savedName: String?): VoiceOption? =
		voices.firstOrNull { !savedName.isNullOrBlank() && it.name == savedName } ?: voices.firstOrNull()

	fun label(voice: VoiceOption, language: AppLanguage = AppLanguage.NL): String {
		val region = voice.country.uppercase().ifBlank { "?" }
		val langName = when (language) {
			AppLanguage.NL -> "Nederlands"
			AppLanguage.EN -> "English"
			AppLanguage.PAP -> "Papiamentu"
		}
		return "$langName ($region) · ${voice.name}"
	}
}
