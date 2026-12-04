package dev.bvengo.modkit.controller

import dev.bvengo.modkit.model.ModManifest
import dev.bvengo.modkit.model.Target
import dev.bvengo.modkit.tasks.MergeLoaderJars
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskProvider

/** Keeps loader builds and Maven coordinates independent of combined downloads. */
internal object CombinedArtifacts {
    fun configure(project: Project, manifest: ModManifest, collect: TaskProvider<Sync>) {
        val combined = project.tasks.register("collectCombinedArtifacts", Sync::class.java) {
            group = "build"
            description = "Collects one checked Fabric/NeoForge binary per Minecraft baseline."
            into(project.layout.buildDirectory.dir("libs"))
        }

        manifest.targets.groupBy { it.minecraft }.forEach { (minecraft, targets) ->
            require(targets.map { it.loader }.toSet() == setOf("fabric", "neoforge")) {
                "packaging.combined_loaders requires both Fabric and NeoForge for $minecraft"
            }
            val fabric = binary(project, targets.single { it.loader == "fabric" })
            val neoForge = binary(project, targets.single { it.loader == "neoforge" })
            val merge = project.tasks.register("mergeLoaderJars$minecraft", MergeLoaderJars::class.java) {
                group = "build"
                description = "Combines the $minecraft Fabric and NeoForge binaries after checking conflicts."
                fabricJar.from(fabric)
                neoForgeJar.from(neoForge)
                outputFile.set(project.layout.buildDirectory.file(
                    "modkit/combined/${manifest.id}-${manifest.version}-mc$minecraft-fabric-neoforge.jar",
                ))
            }
            combined.configure { from(merge) }
        }

        collect.configure {
            into(project.layout.buildDirectory.dir("loader-libs"))
            dependsOn(combined)
        }
    }

    private fun binary(project: Project, target: Target): Configuration {
        val configuration = project.configurations.create("modkitBinary-${target.projectName}") {
            isCanBeConsumed = false
            isCanBeResolved = true
            isTransitive = false
        }
        project.dependencies.add(configuration.name, project.dependencies.project(
            mapOf("path" to ":${target.projectName}", "configuration" to "modkitBinary"),
        ))

        return configuration
    }
}
