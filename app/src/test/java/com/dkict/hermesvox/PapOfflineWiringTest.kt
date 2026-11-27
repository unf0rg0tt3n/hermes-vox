package com.dkict.hermesvox

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PapOfflineWiringTest {
    @Test fun papiamentuUsesOfflineSynthesisAndDownloadUi() {
        val activity = File("src/main/java/com/dkict/hermesvox/MainActivity.kt").readText()
        assertFalse("No silent remote fallback", activity.contains("PapiamentuTtsClient.synthesize"))
        assertTrue(activity.contains("PapOfflineController"))
        assertTrue(activity.contains("papDownloadBar"))
        assertTrue(activity.contains("setProgress("))
        assertTrue(activity.contains("papDeleteAction"))
        assertTrue(activity.contains("PapOfflineController.delete"))
        assertTrue(activity.contains("Stemmodel verwijderen"))
    }
}
