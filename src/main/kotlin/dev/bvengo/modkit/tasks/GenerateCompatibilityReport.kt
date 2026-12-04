package dev.bvengo.modkit.tasks

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

/** Writes the declared compatibility and independent dependency pins for release tooling. */
@CacheableTask
abstract class GenerateCompatibilityReport : DefaultTask() {
    @get:Input
    abstract val content: Property<String>

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun generate() {
        val file = outputFile.get().asFile

        file.parentFile.mkdirs()

        file.writeText(content.get(), Charsets.UTF_8)
    }
}
