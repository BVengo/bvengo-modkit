package dev.bvengo.modkit

import groovy.json.JsonSlurper
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.tomlj.Toml
import java.nio.file.Files
import java.nio.file.Path

@Tag("functional")
internal class CompatibilityFunctionalTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `stable binary coverage reaches loader metadata and a cacheable release report`() {
        val fixture = BootstrapFixture(directory)
        fixture.create(kotlin = true, composite = false)
        Files.delete(directory.resolve("src/main/resources/fabric.mod.json"))

        val original = Files.readString(directory.resolve("mod.toml")) + """

            [compatibility."26.3"]
            minecraft = ">=26.2 <=26.3"
            [metadata]
            name = "Fixture"
            description = "Compatibility fixture."
            licence = "LGPL-3.0"
            environment = "client"
            authors = []
        """.trimIndent()
        fixture.write("mod.toml", original)

        fixture.run("generateModMetadata", "generateCompatibilityReport")
        val fabricDescriptor = directory.resolve(
            "versions/26.3-fabric/build/generated/modkit/resources/fabric.mod.json",
        )
        val fabric = JsonSlurper().parse(fabricDescriptor.toFile()) as Map<*, *>
        val fabricDependencies = fabric["depends"] as Map<*, *>
        assertEquals(listOf("=26.2", "=26.3"), fabricDependencies["minecraft"])

        val neoForgeDescriptor = directory.resolve(
            "versions/26.3-neoforge/build/generated/modkit/resources/META-INF/neoforge.mods.toml",
        )
        val neoForge = Toml.parse(neoForgeDescriptor)
        val neoForgeDependencies = neoForge.getArray("dependencies.fixture")!!
        val minecraftDependency = neoForgeDependencies.getTable(1)
        assertEquals("[26.2],[26.3]", minecraftDependency.getString("versionRange"))

        val reportFile = directory.resolve("build/modkit/compatibility.json")
        val report = JsonSlurper().parse(reportFile.toFile()) as Map<*, *>
        val targets = report["targets"] as List<*>
        assertEquals(2, targets.size)

        targets.forEach { item ->
            val target = item as Map<*, *>
            assertEquals("26.3", target["buildMinecraft"])
            assertEquals(listOf("26.2", "26.3"), target["minecraftVersions"])
        }

        val tasks = arrayOf("generateModMetadata", "generateCompatibilityReport", "--configuration-cache")
        fixture.run(*tasks)

        val reused = fixture.run(*tasks)
        assertTrue(reused.output.contains("Configuration cache entry reused"), reused.output)
        assertEquals(TaskOutcome.UP_TO_DATE, reused.task(":generateCompatibilityReport")?.outcome)

        val updatedManifest = original.replace(">=26.2 <=26.3", "26.3")
        fixture.write("mod.toml", updatedManifest)

        fixture.run(*tasks)
        val updated = JsonSlurper().parse(reportFile.toFile()) as Map<*, *>
        val updatedTargets = updated["targets"] as List<*>
        val updatedTarget = updatedTargets.first() as Map<*, *>
        assertEquals(listOf("26.3"), updatedTarget["minecraftVersions"])
    }
}
