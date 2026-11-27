package com.dkict.hermesvox

import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.CancellationException

data class PapArtifact(val name: String, val size: Long, val sha256: String)

object PapModelInstall {
    const val REVISION = "4f49fc254f11ddb0e35fbf25b6e48b04463a6779"
    val artifacts = listOf(
        PapArtifact("model.onnx", 114027012, "aacf3f58d56070cfd309a263b654c36139dd5a2af2d007b651ec1ed5e7cb4c79"),
        PapArtifact("tokens.txt", 442, "ea75dcdcc879da008a458e366d881398ea56032430730e056e42addc04e5ac69")
    )
    fun verified(dir: File, specs: List<PapArtifact> = artifacts): Boolean = specs.all { spec ->
        val f = File(dir, spec.name)
        f.isFile && f.length() == spec.size && digest(f) == spec.sha256
    }
    private fun digest(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) { val n = input.read(buffer); if (n < 0) break; md.update(buffer, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
    fun install(target: File, specs: List<PapArtifact> = artifacts, cancelled: () -> Boolean,
                progress: (Long, Boolean) -> Unit, fetch: (PapArtifact, OutputStream) -> Unit) {
        val stage = File(target.parentFile, target.name + ".partial")
        stage.deleteRecursively()
        check(stage.mkdirs()) { "Geen modelmap beschikbaar" }
        var received = 0L
        try {
            for (spec in specs) {
                require(spec.name == File(spec.name).name && spec.name != "." && spec.name != "..")
                File(stage, spec.name).outputStream().use { file ->
                    var count = 0L
                    val bounded = object : OutputStream() {
                        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                        override fun write(b: ByteArray, off: Int, len: Int) {
                            if (cancelled()) throw CancellationException("Download geannuleerd")
                            check(count + len <= spec.size) { "Modelbestand groter dan verwacht" }
                            file.write(b, off, len); count += len; received += len
                            progress(received, false)
                        }
                    }
                    fetch(spec, bounded)
                    check(count == spec.size) { "Onvolledige download" }
                    file.fd.sync()
                }
            }
            progress(received, true)
            check(verified(stage, specs)) { "Modelcontrole mislukt (SHA-256)" }
            if (cancelled()) throw CancellationException("Download geannuleerd")
            if (target.exists()) check(target.deleteRecursively()) { "Oud model kon niet worden verwijderd" }
            check(stage.renameTo(target)) { "Modelinstallatie mislukt" }
        } finally { stage.deleteRecursively() }
    }
    fun delete(target: File): Boolean {
        val stage = File(target.parentFile, target.name + ".partial")
        stage.deleteRecursively()
        return target.deleteRecursively()
    }
}
