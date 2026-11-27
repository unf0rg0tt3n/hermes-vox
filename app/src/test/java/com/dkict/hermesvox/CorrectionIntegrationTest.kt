package com.dkict.hermesvox

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CorrectionIntegrationTest {
 @Test fun correctionDashboardIsGatedAndHasPlaybackRetryAndCategorizedMenus() {
  val source = File("src/main/java/com/dkict/hermesvox/MainActivity.kt").readText()
  assertTrue(source.contains("showCorrections"))
  assertTrue(source.contains("correction_opt_in"))
  assertTrue(source.contains("Verbinding"))
  assertTrue(source.contains("Spraak en afspelen"))
  assertTrue(source.contains("Privacy en correcties"))
  assertTrue(source.contains("corrections.capture(pcm"))
  assertTrue(source.contains("capture.accept(id"))
 }
 @Test fun uploadUrlRequiresHttpsAndNeverReusesGatewayPath() {
  assertEquals("https://train.example/api/samples", CorrectionClient.url("https://train.example/api", "samples", false))
  try { CorrectionClient.url("http://train.example", "samples", false); fail() } catch (_: IllegalArgumentException) {}
 }
}
