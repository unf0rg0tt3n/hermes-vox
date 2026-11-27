package com.dkict.hermesvox

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

object WhisperClient {
	private val http = OkHttpClient.Builder()
		.connectTimeout(5, TimeUnit.SECONDS)
		.readTimeout(25, TimeUnit.SECONDS)
		.writeTimeout(15, TimeUnit.SECONDS)
		.build()

	fun transcriptionUrl(baseUrl: String, language: String = "nl"): String {
		val trimmed = baseUrl.trim().trimEnd('/')
		val root = if (trimmed.endsWith("/v1")) trimmed.dropLast(3) else trimmed
		return if (language.equals("pap", ignoreCase = true)) {
			"$root/speech/v1/audio/transcriptions"
		} else {
			"$root/stt/v1/audio/transcriptions"
		}
	}

	fun transcriptionUrl(baseUrl: String, language: AppLanguage): String =
		transcriptionUrl(baseUrl, language.code)

	fun encodeWav(pcm16LittleEndian: ByteArray, sampleRate: Int = 16000): ByteArray {
		val dataSize = pcm16LittleEndian.size
		val totalDataLen = dataSize + 36
		val byteRate = sampleRate * 2
		val out = ByteArrayOutputStream(44 + dataSize)
		fun writeIntLE(v: Int) {
			out.write(v and 0xff)
			out.write((v shr 8) and 0xff)
			out.write((v shr 16) and 0xff)
			out.write((v shr 24) and 0xff)
		}
		fun writeShortLE(v: Int) {
			out.write(v and 0xff)
			out.write((v shr 8) and 0xff)
		}
		out.write("RIFF".toByteArray(Charsets.US_ASCII))
		writeIntLE(totalDataLen)
		out.write("WAVE".toByteArray(Charsets.US_ASCII))
		out.write("fmt ".toByteArray(Charsets.US_ASCII))
		writeIntLE(16)
		writeShortLE(1)
		writeShortLE(1)
		writeIntLE(sampleRate)
		writeIntLE(byteRate)
		writeShortLE(2)
		writeShortLE(16)
		out.write("data".toByteArray(Charsets.US_ASCII))
		writeIntLE(dataSize)
		out.write(pcm16LittleEndian)
		return out.toByteArray()
	}

	fun parseTranscriptionResponse(json: String): String =
		try {
			JSONObject(json).optString("text", "").trim()
		} catch (_: Exception) {
			""
		}

	fun transcribeOrFallback(
		pcmBytes: ByteArray,
		fallbackText: String,
		uploader: (ByteArray) -> String
	): String {
		if (pcmBytes.size < 1600) return fallbackText.trim()
		return try {
			val text = uploader(pcmBytes).trim()
			if (text.isNotEmpty()) text else fallbackText.trim()
		} catch (_: Exception) {
			fallbackText.trim()
		}
	}

	fun buildRequest(
		baseUrl: String,
		token: String,
		pcmBytes: ByteArray,
		model: String? = null,
		language: String = "nl",
		prompt: String? = null
	): Request {
		val resolvedModel = model ?: if (language.equals("pap", ignoreCase = true)) "facebook/mms-1b-all" else "Systran/faster-whisper-small"
		val resolvedPrompt = prompt ?: if (language.equals("pap", ignoreCase = true)) "Hermes Vox." else "Hermes Vox."
		val wav = encodeWav(pcmBytes, 16000)
		val body = MultipartBody.Builder()
			.setType(MultipartBody.FORM)
			.addFormDataPart("model", resolvedModel)
			.addFormDataPart("language", language)
			.addFormDataPart("prompt", resolvedPrompt)
			.addFormDataPart(
				"file",
				"audio.wav",
				wav.toRequestBody("audio/wav".toMediaType())
			)
			.build()
		val reqBuilder = Request.Builder()
			.url(transcriptionUrl(baseUrl, language))
			.post(body)
		if (token.isNotBlank()) {
			reqBuilder.header("Authorization", "Bearer ${token.trim()}")
		}
		return reqBuilder.build()
	}

	fun transcribeWav(
		baseUrl: String,
		token: String,
		pcmBytes: ByteArray,
		model: String? = null,
		language: String = "nl",
		prompt: String? = null
	): String {
		val req = buildRequest(
			baseUrl = baseUrl,
			token = token,
			pcmBytes = pcmBytes,
			model = model,
			language = language,
			prompt = prompt
		)
		http.newCall(req).execute().use { resp ->
			if (!resp.isSuccessful) error("HTTP ${resp.code}")
			val raw = resp.body?.string() ?: ""
			return parseTranscriptionResponse(raw)
		}
	}
}
