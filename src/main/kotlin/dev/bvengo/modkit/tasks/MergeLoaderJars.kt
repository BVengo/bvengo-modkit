package dev.bvengo.modkit.tasks

import dev.bvengo.modkit.packaging.CombinedJar
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Packages checked Fabric and NeoForge binaries as one installable file. */
@CacheableTask
abstract class MergeLoaderJars : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val fabricJar: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val neoForgeJar: ConfigurableFileCollection

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun merge() {
        CombinedJar.merge(fabricJar.singleFile.toPath(), neoForgeJar.singleFile.toPath(), outputFile.get().asFile.toPath())
    }
}
