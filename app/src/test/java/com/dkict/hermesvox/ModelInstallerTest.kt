package com.dkict.hermesvox

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ModelInstallerTest {
 private fun archive(entries: List<String>): ByteArray = ByteArrayOutputStream().also { bytes ->
  ZipOutputStream(bytes).use { zip -> entries.forEach { name -> zip.putNextEntry(ZipEntry(name)); zip.write("data".toByteArray()); zip.closeEntry() } }
 }.toByteArray()
 private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
 @Test fun rejectsTraversalWithoutLeavingPartialModel() {
  val bytes = archive(listOf("vosk-model-small-nl-0.22/../escaped"))
  val parent = Files.createTempDirectory("vosk-test").toFile()
  try {
   assertThrows(IllegalArgumentException::class.java) { ModelInstaller.install(ByteArrayInputStream(bytes), parent, hash(bytes)) }
   assertTrue(parent.list()!!.isEmpty())
  } finally { parent.deleteRecursively() }
 }
 @Test fun rejectsIncompleteOrUnverifiedArchives() {
  val parent = Files.createTempDirectory("vosk-test").toFile()
  try {
   val incomplete = archive(listOf("vosk-model-small-nl-0.22/am/final.mdl"))
   assertThrows(IllegalArgumentException::class.java) { ModelInstaller.install(ByteArrayInputStream(incomplete), parent, hash(incomplete)) }
   val complete = archive(ModelInstaller.requiredFiles.map { "vosk-model-small-nl-0.22/$it" })
   assertThrows(IllegalArgumentException::class.java) { ModelInstaller.install(ByteArrayInputStream(complete), parent, "bad-checksum") }
   assertTrue(parent.list()!!.isEmpty())
  } finally { parent.deleteRecursively() }
 }
 @Test fun installsBundledModelAtomically() {
  val bytes = archive(ModelInstaller.requiredFiles.map { "vosk-model-small-nl-0.22/$it" })
  val parent = Files.createTempDirectory("vosk-test").toFile()
  try {
   val model = ModelInstaller.install(ByteArrayInputStream(bytes), parent, hash(bytes))
   assertTrue(ModelInstaller.requiredFiles.all { model.resolve(it).length() > 0 })
   assertEquals(listOf("model-nl"), parent.list()!!.toList())
  } finally { parent.deleteRecursively() }
 }
}
