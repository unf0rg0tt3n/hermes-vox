package com.dkict.hermesvox

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Only invoked on the single model worker; never trusts a partial previous install. */
object ModelInstaller {
 const val MODEL_SHA256 = "039811c3b829de64e4f123a9f684a53784005b212a346ac0b899dc7efce2ed0a"
 const val SPEAKER_MODEL_SHA256 = "a74d8f51144484813e16af689bb0f916b7a111e2347f467c4933c1166097b5a7"
 val requiredFiles = listOf("am/final.mdl", "conf/model.conf", "conf/mfcc.conf", "graph/HCLr.fst", "graph/Gr.fst")
 val requiredSpeakerFiles = listOf("mfcc.conf", "mean.vec", "transform.mat", "final.ext.raw")
 fun install(archive: InputStream, parent: File, checksum: String): File =
  installArchive(archive, parent, checksum, "model-nl", "vosk-model-small-nl-0.22/", requiredFiles)
 fun installSpeakerModel(archive: InputStream, parent: File, checksum: String = SPEAKER_MODEL_SHA256): File =
  installArchive(archive, parent, checksum, "model-spk", "vosk-model-spk-0.4/", requiredSpeakerFiles)
 private fun installArchive(
  archive: InputStream,
  parent: File,
  checksum: String,
  dirName: String,
  zipPrefix: String,
  expectedFiles: List<String>
 ): File {
  val target = File(parent, dirName)
  val staging = File(parent, "$dirName.tmp")
  val packed = File(parent, "$dirName.zip.tmp")
  staging.deleteRecursively(); check(staging.mkdirs())
  try {
   val digest = MessageDigest.getInstance("SHA-256")
   archive.use { input -> packed.outputStream().use { output ->
    val buffer = ByteArray(65536)
    while (true) {
     check(!Thread.currentThread().isInterrupted) { "Model install cancelled" }
     val count = input.read(buffer); if (count < 0) break
     digest.update(buffer, 0, count); output.write(buffer, 0, count)
    }
   } }
   require(digest.digest().joinToString("") { "%02x".format(it) } == checksum) { "Model checksum mismatch" }
   ZipInputStream(packed.inputStream().buffered()).use { zip ->
    while (true) {
     check(!Thread.currentThread().isInterrupted) { "Model install cancelled" }
     val entry = zip.nextEntry ?: break
     require(entry.name.startsWith(zipPrefix)) { "Unexpected archive root" }
     val relative = entry.name.removePrefix(zipPrefix)
     require(!relative.startsWith("/") && !relative.contains('\\') && relative.split('/').none { it == ".." }) { "Unsafe archive path" }
     val file = File(staging, relative)
     if (entry.isDirectory) file.mkdirs() else { file.parentFile!!.mkdirs(); file.outputStream().use { zip.copyTo(it) } }
    }
   }
   require(expectedFiles.all { File(staging, it).isFile && File(staging, it).length() > 0 }) { "Incomplete model" }
   target.deleteRecursively()
   check(staging.renameTo(target)) { "Cannot publish model" }
   return target
  } finally { staging.deleteRecursively(); packed.delete() }
 }
}
