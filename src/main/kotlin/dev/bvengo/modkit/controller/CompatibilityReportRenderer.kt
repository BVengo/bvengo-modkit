package dev.bvengo.modkit.controller

import dev.bvengo.modkit.model.ModManifest
import dev.bvengo.modkit.model.Target
import dev.bvengo.modkit.registry.DependencyRegistry
import dev.bvengo.modkit.registry.TargetRegistry
import groovy.json.JsonOutput

/** Describes binary coverage without assuming matching dependency compilation baselines. */
internal object CompatibilityReportRenderer {
    fun render(manifest: ModManifest): String {
        val targets = manifest.targets.map { target -> targetEntry(manifest, target) }

        val report = linkedMapOf(
            "schema" to 1,
            "mod" to manifest.id,
            "version" to manifest.version,
            "targets" to targets,
        )

        return JsonOutput.prettyPrint(JsonOutput.toJson(report)) + "\n"
    }

    private fun targetEntry(manifest: ModManifest, target: Target): Map<String, Any?> {
        val pins = TargetRegistry.load(target)
        val nativeRange = manifest.compatibility[target.minecraft]?.get(target.loader)

        val supportedVersions = if (nativeRange == null) {
            manifest.supportedMinecraft[target.projectName]
        } else {
            null
        }

        val dependencies = DependencyRegistry.resolve(manifest, target)
            .associate { dependency -> dependency.key to dependency.coordinate }

        return linkedMapOf(
            "project" to target.projectName,
            "buildMinecraft" to target.minecraft,
            "loader" to target.loader,
            "loaderVersion" to pins.loaderVersion,
            "minecraftVersions" to supportedVersions,
            "nativeMinecraftRange" to nativeRange,
            "dependencies" to dependencies,
        )
    }
}
