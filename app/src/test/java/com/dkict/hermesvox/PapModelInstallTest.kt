package com.dkict.hermesvox

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class PapModelInstallTest {
    @Test fun oversizedResponseIsBoundedBeforeWriting() {
        val root = Files.createTempDirectory("pap-bound").toFile()
        try {
            val target = File(root, "installed")
            try {
                PapModelInstall.install(target, listOf(PapArtifact("model.onnx", 1, "unused")), { false }, { _, _ -> }) { _, out -> out.write(byteArrayOf(1, 2)) }
                fail("oversized response accepted")
            } catch (_: IllegalStateException) { }
            assertFalse(target.exists())
            assertFalse(File(root, "installed.partial").exists())
        } finally { root.deleteRecursively() }
    }

    @Test fun cancellationNeverPublishesPartialModel() {
        val root = Files.createTempDirectory("pap-cancel").toFile()
        try {
            val target = File(root, "installed")
            try {
                PapModelInstall.install(target, listOf(PapArtifact("model.onnx", 1, "unused")), { true }, { _, _ -> }) { _, out -> out.write(1) }
                fail("cancel ignored")
            } catch (_: java.util.concurrent.CancellationException) { }
            assertFalse(target.exists())
            assertFalse(File(root, "installed.partial").exists())
        } finally { root.deleteRecursively() }
    }

    @Test fun verifiedInstallIsAtomicAndRejectsCorruption() {
        val root = Files.createTempDirectory("pap-test").toFile()
        try {
            val bytes = "real test payload".toByteArray()
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val spec = PapArtifact("model.onnx", bytes.size.toLong(), hash)
            val target = File(root, "installed")
            PapModelInstall.install(target, listOf(spec), { false }, { _, _ -> }) { _, out -> out.write(bytes) }
            assertArrayEquals(bytes, File(target, spec.name).readBytes())
            File(target, spec.name).writeText("bad")
            assertFalse(PapModelInstall.verified(target, listOf(spec)))
            try {
                PapModelInstall.install(target, listOf(spec), { false }, { _, _ -> }) { _, out -> out.write("bad".toByteArray()) }
                fail("corruption accepted")
            } catch (_: IllegalStateException) { }
            assertFalse(PapModelInstall.verified(target, listOf(spec)))
            assertFalse(File(root, "installed.partial").exists())
        } finally { root.deleteRecursively() }
    }

    @Test fun deleteRemovesInstalledAndPartialDirectories() {
        val root = Files.createTempDirectory("pap-del").toFile()
        try {
            val target = File(root, "installed")
            target.mkdirs()
            File(target, "model.onnx").writeText("dummy")
            val partial = File(root, "installed.partial")
            partial.mkdirs()
            File(partial, "model.onnx").writeText("partial")
            assertTrue(target.exists())
            assertTrue(partial.exists())

            assertTrue(PapModelInstall.delete(target))
            assertFalse(target.exists())
            assertFalse(partial.exists())
        } finally { root.deleteRecursively() }
    }
}
