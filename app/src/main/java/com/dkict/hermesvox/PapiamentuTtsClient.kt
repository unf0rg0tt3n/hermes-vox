package com.dkict.hermesvox

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object PapiamentuTtsClient {
	private val http = OkHttpClient.Builder()
		.connectTimeout(5, TimeUnit.SECONDS)
		.readTimeout(25, TimeUnit.SECONDS)
		.writeTimeout(15, TimeUnit.SECONDS)
		.build()

	fun speechUrl(baseUrl: String): String {
		val trimmed = baseUrl.trim().trimEnd('/')
		val root = if (trimmed.endsWith("/v1")) trimmed.dropLast(3) else trimmed
		return "$root/speech/v1/audio/speech"
	}

	fun buildRequest(
		baseUrl: String,
		token: String,
		text: String,
		voice: String = "facebook/mms-tts-pap",
		model: String = "facebook/mms-tts-pap"
	): Request {
		val json = JSONObject().apply {
			put("input", text)
			put("voice", voice)
			put("model", model)
			put("response_format", "wav")
		}.toString()
		val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())
		val reqBuilder = Request.Builder()
			.url(speechUrl(baseUrl))
			.post(body)
		if (token.isNotBlank()) {
			reqBuilder.header("Authorization", "Bearer ${token.trim()}")
		}
		return reqBuilder.build()
	}

	fun synthesize(
		baseUrl: String,
		token: String,
		text: String,
		voice: String = "facebook/mms-tts-pap",
		model: String = "facebook/mms-tts-pap"
	): ByteArray {
		val req = buildRequest(baseUrl, token, text, voice, model)
		http.newCall(req).execute().use { resp ->
			if (!resp.isSuccessful) error("HTTP ${resp.code}")
			return resp.body?.bytes() ?: ByteArray(0)
		}
	}
}
