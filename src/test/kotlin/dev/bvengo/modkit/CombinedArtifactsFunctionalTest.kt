package dev.bvengo.modkit

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.CleanupMode
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile

@Tag("functional")
internal class CombinedArtifactsFunctionalTest {
    @TempDir(cleanup = CleanupMode.ON_SUCCESS)
    lateinit var directory: Path

    @Test
    fun `combined collection keeps native artifacts and reuses configuration cache`() {
        val fixture = BootstrapFixture(directory)
        fixture.create(kotlin = true, composite = false, separateLoaderArtifacts = false)
        fixture.write("src/main/java/fixture/Common.java", """
            package fixture;
            public final class Common { public static String value() { return "shared"; } }
        """)
        fixture.write("src/client/java/fixture/ClientOnly.java", """
            package fixture;
            public final class ClientOnly { public static String value() { return Common.value(); } }
        """)
        Files.delete(directory.resolve("src/main/resources/fabric.mod.json"))
        val original = Files.readString(directory.resolve("mod.toml"))
        val packaging = """

            [packaging]
            licence_file = "LICENSE.md"
            [metadata]
            name = "Fixture"
            description = "Combined packaging fixture."
            licence = "LGPL-3.0"
            environment = "client"
            authors = []
        """.trimIndent()
        fixture.write("mod.toml", original + packaging)
        fixture.write("LICENSE.md", "Fixture licence")
        fixture.run("buildAll")

        val binary = directory.resolve("build/libs/fixture-1.0.0-mc26.3-fabric-neoforge.jar")
        ZipFile(binary.toFile()).use { zip ->
            listOf("fabric.mod.json", "META-INF/neoforge.mods.toml", "fixture/Common.class", "fixture/ClientOnly.class",
                "LICENSE.md_fixture-fabric", "LICENSE.md_fixture-neoforge").forEach { name ->
                assertTrue(zip.getEntry(name) != null, name)
            }
        }
        Files.list(directory.resolve("build/libs")).use { assertEquals(1L, it.count()) }
        Files.list(directory.resolve("build/loader-libs")).use { assertEquals(4L, it.count()) }

        fixture.run("buildAll", "--configuration-cache")
        val reused = fixture.run("buildAll", "--configuration-cache")
        assertTrue(reused.output.contains("Configuration cache entry reused"), reused.output)
        assertEquals(TaskOutcome.UP_TO_DATE, reused.task(":mergeLoaderJars26.3")?.outcome)

        fixture.write("src/main/java/fixture/Common.java", """
            package fixture;
            public final class Common {
                public static String value() {
                    //? if fabric {
                    return "fabric";
                    //?} else {
                    /*return "neoforge";
                    *///?}
                }
            }
        """)
        val failed = fixture.run("buildAll", fails = true)
        assertTrue(failed.output.contains("Conflicting loader entry fixture/Common.class"), failed.output)

        fixture.write("mod.toml", (original + packaging).replace("[packaging]", "[packaging]\ncombined_loaders = false"))
        fixture.run("buildAll")
        Files.list(directory.resolve("build/libs")).use { files ->
            val names = files.map { it.fileName.toString() }.toList()
            assertEquals(4, names.size)
            assertTrue(names.none { it.contains("fabric-neoforge") }, names.toString())
        }
    }
}
