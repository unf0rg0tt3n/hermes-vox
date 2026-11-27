package com.dkict.hermesvox

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Resource/wiring regression checks; does not substitute for Android rendering checks. */
class ActionIconsTest {
 private val main = File("src/main/java/com/dkict/hermesvox/MainActivity.kt").readText()
 private val res = File("src/main/res")

 @Test fun iconsFollowRtlAndDisabledStateWithAccessibleTargets() {
  assertTrue(main.contains("setCompoundDrawablesRelative(drawable, null, null, null)"))
  assertTrue(main.contains("button.compoundDrawableTintList = button.textColors"))
  assertTrue("Explicit 48dp minimum height", main.contains("b.minimumHeight = dp(48)"))
  assertTrue("Explicit 48dp minimum width", main.contains("b.minimumWidth = dp(48)"))
  assertTrue("Disabled text/icon tint must differ", main.contains("intArrayOf(-android.R.attr.state_enabled)"))
  assertTrue(main.contains("0xFF8B949E.toInt(), fg"))
  assertTrue(main.contains("marginEnd = dp(6)"))
  assertTrue(File(res, "drawable/ic_send.xml").readText().contains("android:autoMirrored=\"true\""))
 }

 @Test fun actionsKeepDutchLabelsWithDistinctNativeVectors() {
  val actions = mapOf(
   "Kies servergesprek" to "ic_sessions",
   "Herlaad gesprek" to "ic_refresh",
   "Nieuw gesprek" to "ic_add_conversation",
   "Nederlands model laden…" to "ic_mic",
   "Test stem (offline)" to "ic_volume"
  )
  actions.forEach { (label, icon) ->
   assertTrue("Missing action icon for $label", main.contains("button(\"$label\", R.drawable.$icon"))
  }
  listOf("ic_send", "ic_stop", "ic_settings", "ic_clear").forEach {
   assertTrue("Missing direct-button icon $it", main.contains("actionIcon(this, R.drawable.$it"))
  }
  (actions.values + listOf("ic_send", "ic_stop", "ic_settings", "ic_clear", "ic_done")).forEach { icon ->
   val file = File(res, "drawable/$icon.xml")
   assertTrue("Missing vector $icon", file.isFile)
   val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
   assertEquals("vector", root.tagName)
   assertEquals("24dp", root.getAttribute("android:width"))
   assertEquals("24dp", root.getAttribute("android:height"))
   assertTrue(root.getElementsByTagName("path").length > 0)
  }
  assertTrue("Capture completion must have its own icon", main.contains("if (listening) R.drawable.ic_done else R.drawable.ic_mic"))
 }
}
