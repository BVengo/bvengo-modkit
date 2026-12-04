# Consumer configuration

Configure a mod with the ModKit settings, controller and target plugins.

Keep the Gradle wrapper in each mod. ModKit is not published yet, so use an
explicit composite build or a local Maven installation.

## settings.gradle.kts

```kotlin
pluginManagement {
    providers.gradleProperty("modkit.includeBuild").orNull?.let { includeBuild(it) }
    repositories {
        providers.gradleProperty("modkit.repository").orNull?.let { maven(it) }
        maven("https://maven.kikugie.dev/releases")
        maven("https://maven.fabricmc.net/")
        maven("https://maven.neoforged.net/releases/")
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins { id("dev.bvengo.modkit.settings") version "0.1.0" }
rootProject.name = "example"
```

## build.gradle.kts

```kotlin
plugins { id("dev.bvengo.modkit.target") }
```

## stonecutter.gradle.kts

```kotlin
plugins { id("dev.bvengo.modkit.controller") }
stonecutter.active("26.3-fabric")
```

## mod.toml

```toml
schema = 1

[mod]
id = "example"
group = "dev.bvengo"
version = "1.0.0"

[targets]
minecraft = ["26.3"]
loaders = ["fabric", "neoforge"]
vcs = "26.3-fabric"

[dependencies]
fabric_api = true
modmenu = true
annotations = { loaders = ["neoforge"] }

[packaging]
licence_file = "LICENSE.md"

[publishing]
maven = true

[metadata]
name = "Example"
description = "An example mod."
licence = "All Rights Reserved"
environment = "client"
authors = ["Example author"]

[metadata.entrypoints]
client = ["example.FabricEntrypoint"]
modmenu = ["example.ModMenuIntegration"]

[metadata.fabric.depends]
fabric-api = "*"

[metadata.fabric.recommends]
modmenu = "*"

[metadata.mixins]
package = "example.mixin"
client = ["ExampleMixin"]
```

## Running a consumer

From the mod directory:

```sh
./gradlew -Pmodkit.includeBuild=../bvengo-modkit buildAll
```

Native runs use `run/<loader>/<minecraft>/<run name>`. Each version and run
type has separate worlds, settings and Gradle task outputs. Files in older run
directories are preserved and are not moved automatically.

## Combined loader downloads

Projects declaring both loaders produce one combined Fabric/NeoForge binary per
Minecraft baseline by default. To retain separate downloads:

```toml
[packaging]
combined_loaders = false
licence_file = "LICENSE.md"
```

With both loaders declared, `buildAll` places only combined
installable binaries in `build/libs`. Native loader binaries and source archives
remain in `build/loader-libs`. Direct target builds and Maven publications retain
their loader-specific names and dependencies. Single-loader projects keep their
existing collection behaviour.

The merger keeps class names and public APIs intact. It deduplicates identical
entries, retains both descriptors, entry points and licences, and preserves
Fabric's split-environment manifest attributes. Duplicate classes may differ only
in copied Minecraft nested-type public visibility metadata introduced by
NeoForge patches. The Fabric class bytes are retained in that case. Other class
or resource conflicts, signed inputs and conflicting manifest attributes fail
the build. Put loader-specific behaviour in distinct platform classes rather
than selecting one implementation during packaging.

This packaging requires the existing unremapped 26.x targets. It does not combine
Minecraft baselines or remove the need to test both loaders. Test the combined
binaries with real consumers before publishing, including dedicated-server
behaviour where supported.

Use `-Pmodcore.artifacts=../bvengo-modcore/build/loader-libs` for local consumer
compilation. Existing arguments pointing to `build/libs` also search its sibling
`loader-libs` directory. Consumers still require a separate installed ModCore JAR.
