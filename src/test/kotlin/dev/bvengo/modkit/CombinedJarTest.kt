package dev.bvengo.modkit

import dev.bvengo.modkit.packaging.CombinedJar
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.Manifest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal class CombinedJarTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `merge preserves entry points API bytes licences and Fabric environment attributes`() {
        val shared = exampleClass()
        val fabric = archive("fabric.jar", mapOf(
            "api/Shared.class" to shared,
            "fabric/Entry.class" to byteArrayOf(1),
            "LICENSE_fabric" to "Licence".toByteArray(),
        ))
        val neoForge = archive("neoforge.jar", mapOf(
            "api/Shared.class" to shared,
            "neoforge/Entry.class" to byteArrayOf(2),
            "LICENSE_neoforge" to "Licence".toByteArray(),
        ))
        val originalFabric = Files.readAllBytes(fabric)
        val originalNeoForge = Files.readAllBytes(neoForge)
        val output = directory.resolve("combined.jar")

        CombinedJar.merge(fabric, neoForge, output)
        ZipFile(output.toFile()).use { zip ->
            assertArrayEquals(shared, zip.getInputStream(zip.getEntry("api/Shared.class")).readBytes())
            listOf("fabric.mod.json", "META-INF/neoforge.mods.toml", "fabric/Entry.class", "neoforge/Entry.class",
                "LICENSE_fabric", "LICENSE_neoforge").forEach { assertTrue(zip.getEntry(it) != null, it) }
            val manifest = Manifest(zip.getInputStream(zip.getEntry("META-INF/MANIFEST.MF")))
            assertEquals("true", manifest.mainAttributes.getValue("Fabric-Loom-Split-Environment"))
            assertEquals(null, manifest.mainAttributes.getValue("Stonecutter-Node-Project"))
        }
        val first = Files.readAllBytes(output)
        CombinedJar.merge(fabric, neoForge, output)
        assertArrayEquals(first, Files.readAllBytes(output))
        assertArrayEquals(originalFabric, Files.readAllBytes(fabric))
        assertArrayEquals(originalNeoForge, Files.readAllBytes(neoForge))
    }

    @Test
    fun `Minecraft inner class visibility metadata can differ without relocating the API`() {
        val fabric = archive("fabric.jar", mapOf("api/Shared.class" to exampleClass()))
        val neoForge = archive("neoforge.jar", mapOf("api/Shared.class" to exampleClass(innerPublic = true)))
        val output = directory.resolve("combined.jar")

        CombinedJar.merge(fabric, neoForge, output)
        ZipFile(output.toFile()).use { zip ->
            assertArrayEquals(exampleClass(), zip.getInputStream(zip.getEntry("api/Shared.class")).readBytes())
        }
    }

    @Test
    fun `conflicting behaviour resources and mod type visibility fail before replacing output`() {
        val cases = listOf(
            Triple("api/Shared.class", exampleClass(), exampleClass(value = 2)),
            Triple("api/Shared.class", exampleClass(innerType = "api/Shared\$Nested"),
                exampleClass(innerPublic = true, innerType = "api/Shared\$Nested")),
            Triple("fixture.mixins.json", "fabric".toByteArray(), "neoforge".toByteArray()),
        )
        val output = directory.resolve("combined.jar")
        Files.writeString(output, "previous validated output")

        cases.forEach { (name, first, second) ->
            val fabric = archive("fabric.jar", mapOf(name to first))
            val neoForge = archive("neoforge.jar", mapOf(name to second))
            val failure = assertThrows(IllegalArgumentException::class.java) { CombinedJar.merge(fabric, neoForge, output) }
            assertTrue(failure.message!!.contains(name))
            assertEquals("previous validated output", Files.readString(output))
        }
    }

    @Test
    fun `signed inputs and conflicting manifests are rejected`() {
        val fabric = archive("fabric.jar", emptyMap())
        val signed = archive("neoforge.jar", mapOf("META-INF/MOD.SF" to byteArrayOf(1)))
        assertThrows(IllegalArgumentException::class.java) { CombinedJar.merge(fabric, signed, directory.resolve("out.jar")) }

        val conflicting = archive("neoforge.jar", mapOf(
            "META-INF/MANIFEST.MF" to "Manifest-Version: 1.0\r\nFabric-Loom-Split-Environment: false\r\n\r\n".toByteArray(),
        ))
        val failure = assertThrows(IllegalArgumentException::class.java) {
            CombinedJar.merge(fabric, conflicting, directory.resolve("out.jar"))
        }
        assertTrue(failure.message!!.contains("Conflicting manifest attribute"))
    }

    private fun archive(name: String, extra: Map<String, ByteArray>): Path {
        val path = directory.resolve(name)
        val defaults = if (name == "fabric.jar") {
            mapOf("fabric.mod.json" to "{}".toByteArray(), "META-INF/MANIFEST.MF" to
                "Manifest-Version: 1.0\r\nFabric-Loom-Split-Environment: true\r\nStonecutter-Node-Project: fabric\r\n\r\n".toByteArray())
        } else {
            mapOf("META-INF/neoforge.mods.toml" to "modLoader = \"javafml\"".toByteArray())
        }
        ZipOutputStream(Files.newOutputStream(path)).use { zip ->
            (defaults + extra).forEach { (entry, bytes) ->
                zip.putNextEntry(ZipEntry(entry))
                zip.write(bytes)
                zip.closeEntry()
            }
        }

        return path
    }

    private fun exampleClass(value: Int = 1, innerPublic: Boolean = false, innerType: String = "net/minecraft/Example\$Nested"): ByteArray {
        val writer = ClassWriter(0)
        writer.visit(Opcodes.V25, Opcodes.ACC_PUBLIC, "api/Shared", null, "java/lang/Object", null)
        writer.visitInnerClass(innerType, innerType.substringBefore('$'), "Nested",
            Opcodes.ACC_STATIC or if (innerPublic) Opcodes.ACC_PUBLIC else 0)
        val method = writer.visitMethod(Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC, "value", "()I", null, null)
        method.visitCode()
        method.visitLdcInsn(value)
        method.visitInsn(Opcodes.IRETURN)
        method.visitMaxs(1, 0)
        method.visitEnd()
        writer.visitEnd()

        return writer.toByteArray()
    }
}
