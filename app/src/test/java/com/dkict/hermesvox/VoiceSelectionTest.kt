package com.dkict.hermesvox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSelectionTest {
	@Test
	fun prefersNetherlandsOfflineVoicesBeforeBelgiumAndFiltersOnline() {
		val candidates = listOf(
			VoiceOption("nl-BE-language", "nl", "BE", networkRequired = false),
			VoiceOption("nl-nl-x-dma-network", "nl", "NL", networkRequired = true),
			VoiceOption("nl-nl-x-dma-local", "nl", "NL", networkRequired = false),
			VoiceOption("en-us-local", "en", "US", networkRequired = false)
		)
		val offline = VoiceSelection.filterAndSort(candidates, AppLanguage.NL)
		assertEquals(listOf("nl-nl-x-dma-local", "nl-BE-language"), offline.map { it.name })
		// Default overload preserves existing NL behavior
		assertEquals(listOf("nl-nl-x-dma-local", "nl-BE-language"), VoiceSelection.filterAndSort(candidates).map { it.name })
	}

	@Test
	fun prefersUsOfflineVoicesBeforeGbAndFiltersOnlineForEnglish() {
		val candidates = listOf(
			VoiceOption("en-gb-x-gb-local", "en", "GB", networkRequired = false),
			VoiceOption("en-us-x-sfg-network", "en", "US", networkRequired = true),
			VoiceOption("en-us-x-sfg-local", "en", "US", networkRequired = false),
			VoiceOption("en-au-x-sfg-local", "en", "AU", networkRequired = false),
			VoiceOption("nl-nl-x-dma-local", "nl", "NL", networkRequired = false)
		)
		val offline = VoiceSelection.filterAndSort(candidates, AppLanguage.EN)
		assertEquals(listOf("en-us-x-sfg-local", "en-gb-x-gb-local", "en-au-x-sfg-local"), offline.map { it.name })
	}

	@Test
	fun returnsEmptyOfflineVoicesForPapiamentu() {
		val candidates = listOf(
			VoiceOption("pap-cw-local", "pap", "CW", networkRequired = false),
			VoiceOption("nl-nl-x-dma-local", "nl", "NL", networkRequired = false),
			VoiceOption("en-us-local", "en", "US", networkRequired = false)
		)
		val offline = VoiceSelection.filterAndSort(candidates, AppLanguage.PAP)
		assertTrue(offline.isEmpty())
	}

	@Test
	fun selectsSavedVoiceWhenStillAvailableOfflineElseFirstPreferred() {
		val offline = listOf(
			VoiceOption("nl-nl-x-dma-local", "nl", "NL", networkRequired = false),
			VoiceOption("nl-BE-language", "nl", "BE", networkRequired = false)
		)
		assertEquals("nl-BE-language", VoiceSelection.pick(offline, "nl-BE-language")?.name)
		assertEquals("nl-nl-x-dma-local", VoiceSelection.pick(offline, "missing-voice")?.name)
		assertNull(VoiceSelection.pick(emptyList(), "nl-BE-language"))
	}

	@Test
	fun formatsReadableLabelForLanguages() {
		assertEquals(
			"Nederlands (NL) · nl-nl-x-dma-local",
			VoiceSelection.label(VoiceOption("nl-nl-x-dma-local", "nl", "NL", networkRequired = false), AppLanguage.NL)
		)
		assertEquals(
			"English (US) · en-us-local",
			VoiceSelection.label(VoiceOption("en-us-local", "en", "US", networkRequired = false), AppLanguage.EN)
		)
		// Default overload preserves existing label
		assertEquals(
			"Nederlands (BE) · nl-BE-language",
			VoiceSelection.label(VoiceOption("nl-BE-language", "nl", "BE", networkRequired = false))
		)
	}

	@Test
	fun providesTestSentencesPerLanguage() {
		assertEquals(
			"Dit is een test van de lokale Nederlandse stem op Hermes Vox.",
			VoiceSelection.testSentence(AppLanguage.NL)
		)
		assertEquals(
			"This is a test of the local English voice on Hermes Vox.",
			VoiceSelection.testSentence(AppLanguage.EN)
		)
		assertEquals(
			"Esaki ta un prueba di e bos di Papiamentu riba Hermes Vox.",
			VoiceSelection.testSentence(AppLanguage.PAP)
		)
	}
}
