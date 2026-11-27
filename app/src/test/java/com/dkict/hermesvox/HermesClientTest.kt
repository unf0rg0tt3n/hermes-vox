package com.dkict.hermesvox
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
class HermesClientTest {
 // Synthetic values in the exact installed api_server.py envelopes (not captured user history).
 @Test fun listsAuthenticatedServerSessionPage() {
  MockWebServer().use { server ->
   server.enqueue(MockResponse().setBody("""{"object":"list","data":[{"id":"sess-1","title":"Gesprek","source":"api_server"}],"limit":50,"offset":50,"has_more":true}"""))
   val page = HermesClient().sessions(server.url("").toString().trimEnd('/'), "test-only", 50)
   assertEquals("sess-1", page.sessions.single().id)
   assertEquals("Gesprek", page.sessions.single().title)
   assertTrue(page.hasMore)
   val request = server.takeRequest()
   assertEquals("GET", request.method)
   assertEquals("/api/sessions?limit=50&offset=50", request.path)
   assertEquals("Bearer test-only", request.getHeader("Authorization"))
  }
 }

 @Test fun restoresOnlyVisibleTextFromInstalledMessagesEnvelope() {
  MockWebServer().use { server ->
   server.enqueue(MockResponse().setBody("""{"object":"list","session_id":"tip-2","data":[{"role":"system","content":"hidden"},{"role":"user","content":"Hoi"},{"role":"tool","content":"private output"},{"role":"assistant","content":"Hallo","reasoning":"private reasoning"},{"role":"assistant","content":null}],"pagination":{"limit":500,"offset":0,"order":"oldest","returned":5}}"""))
   val restored = HermesClient().messages(server.url("").toString().trimEnd('/'), "test-only", "root-1")
   assertEquals(listOf(HistoryMessage("user", "Hoi"), HistoryMessage("assistant", "Hallo")), restored)
   assertEquals("/api/sessions/root-1/messages?limit=500&offset=0&order=oldest", server.takeRequest().path)
  }
 }
 @Test fun paginatesAllHistoryRowsBeforeReturning() {
  MockWebServer().use { server ->
   val rows = org.json.JSONArray()
   repeat(500) { rows.put(org.json.JSONObject().put("role", "user").put("content", "row-$it")) }
   server.enqueue(MockResponse().setBody(org.json.JSONObject().put("data", rows).toString()))
   server.enqueue(MockResponse().setBody("""{"data":[{"role":"assistant","content":"last"},{"role":"assistant","display_kind":"hidden","content":"must not display"}]}"""))
   val restored = HermesClient().messages(server.url("").toString().trimEnd('/'), "test-only", "s1")
   assertEquals(501, restored.size)
   assertEquals(HistoryMessage("assistant", "last"), restored.last())
   server.takeRequest()
   assertEquals("/api/sessions/s1/messages?limit=500&offset=500&order=oldest", server.takeRequest().path)
  }
 }
 @Test fun cancelledClientCannotStartNewHistoryRequest() {
  MockWebServer().use { server ->
   server.enqueue(MockResponse().setBody("""{"data":[]}"""))
   val client = HermesClient()
   client.cancel()
   assertThrows(java.io.IOException::class.java) {
    client.messages(server.url("").toString().trimEnd('/'), "test-only", "s1")
   }
   assertEquals(0, server.requestCount)
  }
 }
 @Test fun cancelActiveCallAbortsCurrentCallWithoutClosingClient() {
  MockWebServer().use { server ->
   server.enqueue(MockResponse().setBody("""{"data":[]}"""))
   val client = HermesClient()
   client.cancelActiveCall()
   val restored = client.messages(server.url("").toString().trimEnd('/'), "test-only", "s1")
   assertTrue(restored.isEmpty())
   assertEquals(1, server.requestCount)
  }
 }
 @Test fun streamsExistingSessionUsingBearerAndNoModelOverride() {
  MockWebServer().use { server ->
   server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("event: assistant.delta\ndata: {\"delta\":\"Hallo\"}\n\nevent: done\ndata: {}\n\n"))
   val events = mutableListOf<String>()
   HermesClient().chat(server.url("").toString().trimEnd('/'), "test-only", "sess-1", "Hoi", {}) { event, _ -> events.add(event) }
   val request = server.takeRequest()
   assertEquals("/api/sessions/sess-1/chat/stream", request.path)
   assertEquals("Bearer test-only", request.getHeader("Authorization"))
   assertEquals("{\"message\":\"Hoi\"}", request.body.readUtf8())
   assertEquals(listOf("assistant.delta", "done"), events)
  }
 }
 @Test fun createsSessionAndReusesReturnedId() {
  MockWebServer().use { server ->
   server.enqueue(MockResponse().setBody("{\"object\":\"hermes.session\",\"session\":{\"id\":\"new-1\"}}"))
   server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("event: done\ndata: {}\n\n"))
   var session = ""
   HermesClient().chat(server.url("").toString().trimEnd('/'), "test-only", "", "hi", {session=it}) { _,_ -> }
   assertEquals("new-1", session)
   assertEquals("/api/sessions", server.takeRequest().path)
   assertEquals("/api/sessions/new-1/chat/stream", server.takeRequest().path)
  }
 }
 @Test fun rejectsRedirectWithoutForwardingCredential() {
  MockWebServer().use { server ->
   server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/other"))
   assertThrows(java.io.IOException::class.java) {
    HermesClient().chat(server.url("").toString().trimEnd('/'), "test-only", "s1", "hi", {}) { _,_ -> }
   }
   assertEquals(1, server.requestCount)
  }
 }
 @Test fun incompleteStreamFailsClosed() {
  MockWebServer().use { server ->
   server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("event: assistant.delta\ndata: {\"text\":\"partial\"}\n\n"))
   assertThrows(java.io.IOException::class.java) { HermesClient().chat(server.url("").toString().trimEnd('/'), "test-only", "s1", "hi", {}) { _,_ -> } }
  }
 }
 @Test fun stopsActiveRunViaApi() {
  MockWebServer().use { server ->
   server.enqueue(MockResponse().setBody("{\"status\":\"stopping\"}"))
   HermesClient().stopRun(server.url("").toString().trimEnd('/'), "test-only", "run_123")
   val req = server.takeRequest()
   assertEquals("POST", req.method)
   assertEquals("/v1/runs/run_123/stop", req.path)
   assertEquals("Bearer test-only", req.getHeader("Authorization"))
  }
 }
}
