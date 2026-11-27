package com.dkict.hermesvox
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class HermesClient {
 private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
  .readTimeout(0, TimeUnit.SECONDS).connectTimeout(20, TimeUnit.SECONDS).build()
 @Volatile private var active: Call? = null
 private var closed = false
 @Synchronized fun cancelActiveCall() { active?.cancel(); active = null }
 @Synchronized fun cancel() { closed = true; active?.cancel(); active = null }
 @Synchronized private fun activate(call: Call) {
  if (closed) { call.cancel(); throw IOException("Client closed") }
  active = call
 }
 private fun request(base: String, token: String, path: String, body: JSONObject): Request =
  Request.Builder().url(base + path).header("Authorization", "Bearer $token")
   .post(body.toString().toRequestBody("application/json".toMediaType())).build()
 data class ServerSession(val id: String, val title: String, val source: String)
 data class SessionPage(val sessions: List<ServerSession>, val hasMore: Boolean)
 private fun get(base: String, token: String, path: String): JSONObject {
  require(token.isNotBlank())
  val call = http.newBuilder().readTimeout(30, TimeUnit.SECONDS).build().newCall(
   Request.Builder().url(base + path).header("Authorization", "Bearer $token").get().build())
  activate(call)
  return call.execute().use { response ->
   if (!response.isSuccessful) throw IOException("History HTTP ${response.code}")
   JSONObject(response.body!!.string())
  }
 }
 fun sessions(base: String, token: String, offset: Int = 0): SessionPage {
  require(offset >= 0)
  val json = get(base, token, "/api/sessions?limit=50&offset=$offset")
  val rows = json.getJSONArray("data")
  return SessionPage((0 until rows.length()).map { i ->
   val row = rows.getJSONObject(i)
   ServerSession(row.getString("id"), row.optString("title").takeUnless { it == "null" }.orEmpty(), row.optString("source"))
  }, json.getBoolean("has_more"))
 }
 fun messages(base: String, token: String, id: String): List<HistoryMessage> {
  require(Regex("[A-Za-z0-9._-]+").matches(id))
  val result = mutableListOf<HistoryMessage>()
  var offset = 0
  do {
   val json = get(base, token, "/api/sessions/$id/messages?limit=500&offset=$offset&order=oldest")
   val rows = json.getJSONArray("data")
   for (i in 0 until rows.length()) {
    val row = rows.getJSONObject(i)
    val role = row.optString("role")
    val content = row.opt("content")
    if (row.optString("display_kind") != "hidden" && (role == "user" || role == "assistant") && content is String && content.isNotBlank())
     result += HistoryMessage(role, content)
   }
   offset += rows.length()
   if (rows.length() < 500) break
   if (offset >= 100000) throw IOException("History too large")
  } while (true)
  return result
 }
 fun chat(base: String, token: String, session: String, message: String,
          onSession: (String)->Unit, onEvent: (String, JSONObject)->Unit) {
  require(token.isNotBlank()) { "Gateway credential required" }
  var id = session.trim()
  if (id.isEmpty()) {
   val call = http.newCall(request(base, token, "/api/sessions", JSONObject()))
   activate(call)
   call.execute().use { response ->
    if (!response.isSuccessful) throw IOException("Session HTTP ${response.code}")
    id = JSONObject(response.body!!.string()).getJSONObject("session").getString("id")
   }
   onSession(id)
  }
  require(Regex("[A-Za-z0-9._-]+").matches(id)) { "Invalid session ID" }
  val call = http.newCall(request(base, token, "/api/sessions/$id/chat/stream", JSONObject().put("message", message)))
  activate(call)
  call.execute().use { response ->
   if (!response.isSuccessful) throw IOException("Chat HTTP ${response.code}")
   if (response.header("Content-Type")?.startsWith("text/event-stream") != true) throw IOException("Expected SSE")
   var completed = false
   SseReader.read(response.body!!.charStream().buffered()) { event, data ->
    val json = JSONObject(data)
    if (event == "done") completed = true
    onEvent(event, json)
   }
   if (!completed) throw IOException("Stream ended before done; check session before retrying")
  }
 }
 fun stopRun(base: String, token: String, runId: String) {
  require(token.isNotBlank()) { "Gateway credential required" }
  require(Regex("[A-Za-z0-9._-]+").matches(runId)) { "Invalid run ID" }
  val call = http.newCall(request(base, token, "/v1/runs/$runId/stop", JSONObject()))
  call.execute().use { response ->
   if (!response.isSuccessful) throw IOException("Stop HTTP ${response.code}")
  }
 }
}
