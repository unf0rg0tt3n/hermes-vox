package com.dkict.hermesvox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppLanguageTest {
	@Test
	fun supportsDutchEnglishAndPapiamentu() {
		assertEquals(3, AppLanguage.entries.size)
		assertEquals(AppLanguage.NL, AppLanguage.fromCode("nl"))
		assertEquals(AppLanguage.EN, AppLanguage.fromCode("en"))
		assertEquals(AppLanguage.PAP, AppLanguage.fromCode("pap"))
		assertEquals(AppLanguage.NL, AppLanguage.fromCode("unknown"))
		assertEquals(AppLanguage.NL, AppLanguage.fromCode(null))

		assertEquals(AppLanguage.NL, AppLanguage.fromStored("NL"))
		assertEquals(AppLanguage.EN, AppLanguage.fromStored("EN"))
		assertEquals(AppLanguage.PAP, AppLanguage.fromStored("PAP"))
		assertEquals(AppLanguage.NL, AppLanguage.fromStored("invalid"))
	}

	@Test
	fun providesLanguageMetadataAndEndpoints() {
		assertEquals("nl", AppLanguage.NL.code)
		assertEquals("Nederlands", AppLanguage.NL.displayName)
		assertTrue(AppLanguage.NL.isLocalTtsSupported)
		assertEquals(
			"https://voice.example.com/stt/v1/audio/transcriptions",
			AppLanguage.NL.sttEndpoint("https://voice.example.com/")
		)

		assertEquals("en", AppLanguage.EN.code)
		assertEquals("English", AppLanguage.EN.displayName)
		assertTrue(AppLanguage.EN.isLocalTtsSupported)
		assertEquals(
			"https://voice.example.com/stt/v1/audio/transcriptions",
			AppLanguage.EN.sttEndpoint("https://voice.example.com/")
		)

		assertEquals("pap", AppLanguage.PAP.code)
		assertEquals("Papiamentu (Kòrsou/Boneiru)", AppLanguage.PAP.displayName)
		assertFalse(AppLanguage.PAP.isLocalTtsSupported)
		assertEquals(
			"https://voice.example.com/speech/v1/audio/transcriptions",
			AppLanguage.PAP.sttEndpoint("https://voice.example.com/")
		)
		assertEquals(
			"https://voice.example.com/speech/v1/audio/speech",
			AppLanguage.PAP.ttsEndpoint("https://voice.example.com/")
		)
	}

	@Test
	fun providesPreviewSentencesPerLanguage() {
		assertEquals(
			"Dit is een test van de lokale Nederlandse stem op Hermes Vox.",
			AppLanguage.NL.testSentence
		)
		assertEquals(
			"This is a test of the local English voice on Hermes Vox.",
			AppLanguage.EN.testSentence
		)
		assertEquals(
			"Esaki ta un prueba di e bos di Papiamentu riba Hermes Vox.",
			AppLanguage.PAP.testSentence
		)
	}

	@Test
	fun settingsPersistAppLanguageAndWireToUi() {
		val source = File("src/main/java/com/dkict/hermesvox/MainActivity.kt").readText()
		val speechMenu = source.substringAfter("settingsTarget = category(\"Spraak en afspelen\")").substringBefore("settingsTarget = category(\"Voice Match\")")
		assertTrue(speechMenu.contains("AppLanguage.entries"))
		assertTrue(speechMenu.contains("AppLanguage.PREF_KEY"))
		assertTrue(source.contains("AppLanguage.fromStored(prefs.getString(AppLanguage.PREF_KEY, null))"))
		assertTrue(source.contains("currentLanguage.code"))
	}
}
