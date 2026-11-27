package com.dkict.hermesvox

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.concurrent.TimeUnit

object CorrectionClient {
 private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
  .callTimeout(30, TimeUnit.SECONDS).build()
 fun url(base: String, path: String, debug: Boolean): String = EndpointPolicy.validate(base, debug).trimEnd('/') + "/" + path
 private fun call(base: String, token: String, path: String, body: JSONObject? = null): String {
  val r = Request.Builder().url(url(base, path, BuildConfig.DEBUG)).header("Authorization", "Bearer $token")
  if (body != null) r.post(body.toString().toRequestBody("application/json".toMediaType()))
  http.newCall(r.build()).execute().use {
   check(it.isSuccessful) { "Correctieservice HTTP ${it.code}" }
   return it.body?.string() ?: error("Leeg antwoord")
  }
 }
 fun sync(store: CorrectionStore, base: String, token: String) {
  for (s in store.list().filter { it.state == "queued" }) {
   val payload = JSONObject().put("id", s.id).put("profile", s.profile).put("original", s.original)
    .put("corrected", s.corrected).put("model", s.model).put("consent", true)
    .put("audio", Base64.getEncoder().encodeToString(WhisperClient.encodeWav(store.audio(s.id).readBytes())))
   val response = JSONObject(call(base, token, "samples", payload))
   check(response.getString("id") == s.id)
   store.acknowledged(s.id)
  }
  val rows = JSONArray(call(base, token, "jobs"))
  for (i in 0 until rows.length()) {
   val j = rows.getJSONObject(i)
   if (j.getString("state") == "succeeded") {
    val id = j.getString("id").substringAfterLast(':')
    if (store.list().any { it.id == id && it.state == "submitted" }) store.complete(id)
   }
  }
 }
 fun jobs(base: String, token: String): String = call(base, token, "jobs")
}
