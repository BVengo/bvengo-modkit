package dev.bvengo.modkit.packaging

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.Attributes
import java.util.jar.Manifest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Combines unremapped loader binaries without changing public class names. */
internal object CombinedJar {
    fun merge(fabric: Path, neoForge: Path, output: Path) {
        val entries = read(fabric)
        val neoForgeEntries = read(neoForge)
        require("fabric.mod.json" in entries) { "Fabric input has no fabric.mod.json" }
        require("META-INF/neoforge.mods.toml" in neoForgeEntries) { "NeoForge input has no mod descriptor" }

        val manifest = mergeManifests(entries.remove("META-INF/MANIFEST.MF"), neoForgeEntries.remove("META-INF/MANIFEST.MF"))
        neoForgeEntries.forEach { (name, bytes) ->
            val existing = entries[name]
            require(existing == null || equivalent(name, existing, bytes)) {
                "Conflicting loader entry $name. Move loader-specific behaviour into distinct platform classes."
            }
            entries.putIfAbsent(name, bytes)
        }

        Files.createDirectories(output.parent)
        ZipOutputStream(Files.newOutputStream(output)).use { zip ->
            write(zip, "META-INF/MANIFEST.MF", manifest)
            entries.toSortedMap().forEach { (name, bytes) -> write(zip, name, bytes) }
        }
    }

    private fun read(path: Path): MutableMap<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        ZipFile(path.toFile()).use { zip ->
            zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
                val name = entry.name
                require(!name.startsWith('/') && '\\' !in name && name.split('/').none { it == ".." }) {
                    "Unsafe archive entry $name"
                }
                require(!Regex("META-INF/[^/]+\\.(SF|RSA|DSA|EC)", RegexOption.IGNORE_CASE).matches(name)) {
                    "Signed loader archives cannot be combined: $name"
                }
                require(entries.put(name, zip.getInputStream(entry).use { it.readBytes() }) == null) {
                    "Duplicate archive entry $name"
                }
            }
        }

        return entries
    }

    private fun equivalent(name: String, fabric: ByteArray, neoForge: ByteArray): Boolean {
        if (fabric.contentEquals(neoForge)) {
            return true
        }

        return name.endsWith(".class") && normalise(fabric).contentEquals(normalise(neoForge))
    }

    private fun normalise(bytes: ByteArray): ByteArray {
        val writer = ClassWriter(0)
        val visitor = object : ClassVisitor(Opcodes.ASM9, writer) {
            override fun visitInnerClass(name: String, outerName: String?, innerName: String?, access: Int) {
                // NeoForge widens some Minecraft nested types. Their copied InnerClasses
                // visibility is descriptive metadata, not a change to this mod's code.
                val visibility = if (name.startsWith("net/minecraft/")) access and Opcodes.ACC_PUBLIC.inv() else access
                super.visitInnerClass(name, outerName, innerName, visibility)
            }
        }
        ClassReader(bytes).accept(visitor, 0)

        return writer.toByteArray()
    }

    private fun mergeManifests(fabric: ByteArray?, neoForge: ByteArray?): ByteArray {
        val merged = fabric?.inputStream()?.use(::Manifest) ?: Manifest()
        val other = neoForge?.inputStream()?.use(::Manifest) ?: Manifest()
        require(merged.entries.isEmpty() && other.entries.isEmpty()) { "Manifest sections require explicit merge support" }

        other.mainAttributes.forEach { (key, value) ->
            if (key.toString() != "Stonecutter-Node-Project") {
                val existing = merged.mainAttributes.putIfAbsent(key, value)
                require(existing == null || existing == value) { "Conflicting manifest attribute $key" }
            }
        }
        merged.mainAttributes.remove(Attributes.Name("Stonecutter-Node-Project"))
        merged.mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"

        return ByteArrayOutputStream().use { stream ->
            merged.write(stream)
            stream.toByteArray()
        }
    }

    private fun write(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name).apply { time = 0L })
        zip.write(bytes)
        zip.closeEntry()
    }
}
