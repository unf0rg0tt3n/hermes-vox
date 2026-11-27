package com.dkict.hermesvox

enum class AppLanguage(
	val code: String,
	val displayName: String,
	val isLocalTtsSupported: Boolean,
	val testSentence: String
) {
	NL(
		code = "nl",
		displayName = "Nederlands",
		isLocalTtsSupported = true,
		testSentence = "Dit is een test van de lokale Nederlandse stem op Hermes Vox."
	),
	EN(
		code = "en",
		displayName = "English",
		isLocalTtsSupported = true,
		testSentence = "This is a test of the local English voice on Hermes Vox."
	),
	PAP(
		code = "pap",
		displayName = "Papiamentu (Kòrsou/Boneiru)",
		isLocalTtsSupported = false,
		testSentence = "Esaki ta un prueba di e bos di Papiamentu riba Hermes Vox."
	);

	fun sttEndpoint(baseUrl: String): String {
		val trimmed = baseUrl.trim().trimEnd('/')
		val root = if (trimmed.endsWith("/v1")) trimmed.dropLast(3) else trimmed
		return when (this) {
			PAP -> "$root/speech/v1/audio/transcriptions"
			else -> "$root/stt/v1/audio/transcriptions"
		}
	}

	fun ttsEndpoint(baseUrl: String): String {
		val trimmed = baseUrl.trim().trimEnd('/')
		val root = if (trimmed.endsWith("/v1")) trimmed.dropLast(3) else trimmed
		return "$root/speech/v1/audio/speech"
	}

	companion object {
		const val PREF_KEY = "app_language"

		fun fromCode(code: String?): AppLanguage {
			if (code.isNullOrBlank()) return NL
			return entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) } ?: NL
		}

		fun fromStored(stored: String?): AppLanguage {
			if (stored.isNullOrBlank()) return NL
			return entries.firstOrNull { it.name.equals(stored.trim(), ignoreCase = true) } ?: NL
		}
	}
}
