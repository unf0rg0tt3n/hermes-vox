package com.dkict.hermesvox

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PapiamentuTtsClientTest {
	@Test
	fun formatsSpeechEndpointUrl() {
		assertEquals(
			"https://voice.example.com/speech/v1/audio/speech",
			PapiamentuTtsClient.speechUrl("https://voice.example.com/")
		)
		assertEquals(
			"http://192.0.2.10:8642/speech/v1/audio/speech",
			PapiamentuTtsClient.speechUrl("http://192.0.2.10:8642/v1")
		)
	}

	@Test
	fun buildsCorrectSpeechRequestPayload() {
		val req = PapiamentuTtsClient.buildRequest(
			baseUrl = "https://voice.example.com",
			token = "token-pap-123",
			text = "Bon dia, kon ta bai?"
		)
		assertEquals("https://voice.example.com/speech/v1/audio/speech", req.url.toString())
		assertEquals("Bearer token-pap-123", req.header("Authorization"))

		val buffer = okio.Buffer()
		req.body?.writeTo(buffer)
		val bodyJson = JSONObject(buffer.readUtf8())
		assertEquals("Bon dia, kon ta bai?", bodyJson.getString("input"))
		assertEquals("facebook/mms-tts-pap", bodyJson.optString("voice", "facebook/mms-tts-pap"))
	}

	@Test
	fun synthesizesAudioOverHttp() {
		val server = MockWebServer()
		val fakeWav = byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x01, 0x02, 0x03)
		server.enqueue(
			MockResponse()
				.setResponseCode(200)
				.setHeader("Content-Type", "audio/wav")
				.setBody(okio.Buffer().write(fakeWav))
		)
		server.start()

		try {
			val result = PapiamentuTtsClient.synthesize(
				baseUrl = server.url("/").toString(),
				token = "test-token",
				text = "Bon dia"
			)
			assertArrayEquals(fakeWav, result)

			val recorded = server.takeRequest()
			assertEquals("/speech/v1/audio/speech", recorded.path)
			assertEquals("Bearer test-token", recorded.getHeader("Authorization"))
			val json = JSONObject(recorded.body.readUtf8())
			assertEquals("Bon dia", json.getString("input"))
		} finally {
			server.shutdown()
		}
	}
}
