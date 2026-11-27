package com.dkict.hermesvox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhisperClientTest {
	@Test
	fun encodesValid16kMonoWavHeader() {
		val pcm = ByteArray(3200) { 1 }
		val wav = WhisperClient.encodeWav(pcm, 16000)
		assertEquals(44 + pcm.size, wav.size)
		assertEquals("RIFF", String(wav, 0, 4))
		assertEquals("WAVE", String(wav, 8, 4))
		assertEquals("fmt ", String(wav, 12, 4))
		assertEquals("data", String(wav, 36, 4))
	}

	@Test
	fun buildsSttEndpointFromBaseUrl() {
		assertEquals(
			"https://voice.example.com/stt/v1/audio/transcriptions",
			WhisperClient.transcriptionUrl("https://voice.example.com/")
		)
		assertEquals(
			"http://192.0.2.10:8642/stt/v1/audio/transcriptions",
			WhisperClient.transcriptionUrl("http://192.0.2.10:8642")
		)
	}

	@Test
	fun buildsEndpointPerLanguage() {
		assertEquals(
			"https://voice.example.com/stt/v1/audio/transcriptions",
			WhisperClient.transcriptionUrl("https://voice.example.com/", "nl")
		)
		assertEquals(
			"https://voice.example.com/stt/v1/audio/transcriptions",
			WhisperClient.transcriptionUrl("https://voice.example.com/", "en")
		)
		assertEquals(
			"https://voice.example.com/speech/v1/audio/transcriptions",
			WhisperClient.transcriptionUrl("https://voice.example.com/", "pap")
		)
		assertEquals(
			"https://voice.example.com/speech/v1/audio/transcriptions",
			WhisperClient.transcriptionUrl("https://voice.example.com/", AppLanguage.PAP)
		)
	}

	@Test
	fun buildsRequestWithBearerAndLanguageRouting() {
		val pcm = ByteArray(3200) { 0 }
		val reqNl = WhisperClient.buildRequest(
			baseUrl = "https://voice.example.com",
			token = "secret123",
			pcmBytes = pcm,
			language = "nl"
		)
		assertEquals("https://voice.example.com/stt/v1/audio/transcriptions", reqNl.url.toString())
		assertEquals("Bearer secret123", reqNl.header("Authorization"))

		val reqPap = WhisperClient.buildRequest(
			baseUrl = "https://voice.example.com",
			token = "secret123",
			pcmBytes = pcm,
			language = "pap"
		)
		assertEquals("https://voice.example.com/speech/v1/audio/transcriptions", reqPap.url.toString())
	}

	@Test
	fun parsesTextAndFallsBackOnError() {
		assertEquals("Hermes Vox bij de bakker.", WhisperClient.parseTranscriptionResponse("""{"text":"  Hermes Vox bij de bakker. "}"""))
		assertEquals("", WhisperClient.parseTranscriptionResponse("""{}"""))

		val ok = WhisperClient.transcribeOrFallback(ByteArray(1600), "hermes fox") { "Hermes Vox" }
		assertEquals("Hermes Vox", ok)

		val fallback = WhisperClient.transcribeOrFallback(ByteArray(1600), "hermes fox") { error("offline") }
		assertEquals("hermes fox", fallback)
		assertTrue(WhisperClient.transcribeOrFallback(ByteArray(0), "hermes fox") { "ignored" } == "hermes fox")
	}
}
