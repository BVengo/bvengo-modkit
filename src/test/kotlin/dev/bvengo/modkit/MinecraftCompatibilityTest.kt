package dev.bvengo.modkit

import dev.bvengo.modkit.model.Target
import dev.bvengo.modkit.registry.DependencyRegistry
import dev.bvengo.modkit.registry.ManifestReader
import dev.bvengo.modkit.registry.MinecraftReleases
import dev.bvengo.modkit.registry.TargetRegistry
import dev.bvengo.modkit.target.MetadataRenderer
import groovy.json.JsonSlurper
import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.tomlj.Toml

internal class MinecraftCompatibilityTest {
    private val manifest = """
        schema = 1
        [mod]
        id = "fixture"
        group = "dev.bvengo.fixture"
        version = "1.0.0"
        [targets]
        minecraft = ["26.1"]
        loaders = ["fabric", "neoforge"]
        vcs = "26.1-fabric"
        [metadata]
        name = "Fixture"
        description = "Compatibility fixture."
        licence = "LGPL-3.0"
        environment = "client"
        authors = []
    """.trimIndent()

    @Test
    fun `target ranges expand stable releases without snapshots or implicit future versions`() {
        val text = manifest.replace("minecraft = [\"26.1\"]", "minecraft = [\">=26.1 <26.2\", \"26.3\"]")
        val parsed = ManifestReader.read(text, "fixture/mod.toml")
        assertEquals(
            listOf(
                "26.1-fabric", "26.1-neoforge",
                "26.1.1-fabric", "26.1.1-neoforge",
                "26.1.2-fabric", "26.1.2-neoforge",
                "26.3-fabric", "26.3-neoforge",
            ),
            parsed.targets.map { it.projectName },
        )

        assertEquals(listOf("26.1", "26.1.1", "26.1.2", "26.2", "26.3", "26.4"), MinecraftReleases.available)
    }

    @Test
    fun `26_4 targets use separate ModCore binaries and exact release metadata`() {
        val text = manifest.replace("26.1", "26.4") + "\n[dependencies]\nmodcore = true"
        val parsed = ManifestReader.read(text, "fixture/mod.toml")

        for (target in parsed.targets) {
            val pins = TargetRegistry.load(target)
            val dependency = DependencyRegistry.resolve(parsed, target).single()

            assertEquals(listOf("26.4"), parsed.supportedMinecraft.getValue(target.projectName))
            assertEquals("dev.bvengo:bvengomodcore-${target.loader}:0.1.0-mc26.4", dependency.coordinate)
            assertEquals(if (target.loader == "fabric") "=26.4" else "[26.4]", pins.minecraftRange)
        }

        assertThrows(IllegalArgumentException::class.java) {
            MinecraftReleases.select("26.5", "fixture")
        }
    }

    @Test
    fun `comparison uses numeric components rather than lexical ordering`() {
        val patchVersions = MinecraftReleases.select(">26.1 <=26.1.2", "fixture")
        assertEquals(listOf("26.1.1", "26.1.2"), patchVersions)

        val numericallyOrderedVersions = MinecraftReleases.select(">=26.1.2 <26.1.10", "fixture")
        assertEquals(listOf("26.1.2"), numericallyOrderedVersions)

        val equivalentBaseline = MinecraftReleases.select("=26.1.0", "fixture")
        assertEquals(listOf("26.1"), equivalentBaseline)
    }

    @Test
    fun `one binary advertises only the selected stable releases in both loader formats`() {
        val text = manifest + """

            [compatibility."26.1"]
            minecraft = ">=26.1 <=26.1.2"
        """.trimIndent()

        val parsed = ManifestReader.read(text, "fixture/mod.toml")
        assertEquals(2, parsed.targets.size)

        for (target in parsed.targets) {
            val versions = parsed.supportedMinecraft.getValue(target.projectName)
            assertEquals(listOf("26.1", "26.1.1", "26.1.2"), versions)

            val pins = TargetRegistry.load(target)
            val range = if (target.loader == "fabric") {
                ">=26.1 <=26.1.2"
            } else {
                versions.joinToString(",") { "[$it]" }
            }

            val metadataValues = mapOf(
                "version" to "1.0.0",
                "loader_version" to pins.loaderVersion,
                "java_version" to "25",
                "minecraft_range" to range,
                "minecraft_versions" to versions.joinToString(","),
            )

            val files = MetadataRenderer.render(parsed, target, pins, metadataValues)
            if (target.loader == "fabric") {
                val metadata = JsonSlurper().parseText(files.getValue("fabric.mod.json")) as Map<*, *>
                val dependencies = metadata["depends"] as Map<*, *>
                assertEquals(listOf("=26.1", "=26.1.1", "=26.1.2"), dependencies["minecraft"])
            } else {
                val metadata = Toml.parse(files.getValue("META-INF/neoforge.mods.toml"))
                assertFalse(metadata.hasErrors())

                val dependencies = metadata.getArray("dependencies.fixture")!!
                val minecraftDependency = dependencies.getTable(1)
                assertEquals("[26.1],[26.1.1],[26.1.2]", minecraftDependency.getString("versionRange"))
            }
        }
    }

    @Test
    fun `consumer and ModCore build versions and compatibility remain independent`() {
        val text = manifest.replace("26.1", "26.1.1") + """

            [dependencies]
            modcore = true
            [compatibility."26.1.1"]
            minecraft = ">=26.1.1 <=26.1.2"
            [overrides.targets."26.1.1.neoforge".dependencies]
            modcore = "0.2.0-mc26.1.1"
        """.trimIndent()

        val parsed = ManifestReader.read(text, "fixture/mod.toml")
        assertEquals(listOf("26.1.1", "26.1.2"), parsed.supportedMinecraft["26.1.1-fabric"])

        val fabricDependency = DependencyRegistry.resolve(parsed, Target("26.1.1", "fabric")).single()
        assertEquals("dev.bvengo:bvengomodcore-fabric:0.1.0-mc26.1", fabricDependency.coordinate)

        val neoForgeDependency = DependencyRegistry.resolve(parsed, Target("26.1.1", "neoforge")).single()
        assertEquals("dev.bvengo:bvengomodcore-neoforge:0.2.0-mc26.1.1", neoForgeDependency.coordinate)
    }

    @Test
    fun `invalid ambiguous empty and prerelease selections fail with source locations`() {
        val invalid = listOf(
            manifest.replace("[\"26.1\"]", "[\"26.1-rc-1\"]"),
            manifest.replace("[\"26.1\"]", "[\">=26.1-pre-1 <26.2\"]"),
            manifest.replace("[\"26.1\"]", "[\">=26.1 <26.2\", \"26.1.2\"]"),
            manifest.replace("[\"26.1\"]", "[\">26.3 <26.2\"]"),
            manifest + "\n[compatibility.\"26.1\"]\nminecraft = \"26.2\"",
            manifest + "\n[compatibility.\"26.1\"]\nminecraft = \">=26.1 <26.2\"\nfabric = \"*\"",
            manifest + "\n[compatibility.\"26.1\"]\nminecraft = true",
        )

        for (text in invalid) {
            val failure = assertThrows(GradleException::class.java) {
                ManifestReader.read(text, "fixture/mod.toml")
            }
            assertTrue(failure.message!!.startsWith("fixture/mod.toml:"), failure.message)
        }
    }
}
