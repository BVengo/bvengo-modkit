# ModKit

Shared Gradle tooling for BVengo's Fabric and NeoForge mods. Supports stable
Minecraft releases from 26.1 through 26.3, including patch releases.

## Running

Requires Java 25. Use the included Gradle 9.6.0 wrapper.

- `./gradlew check`: unit tests, functional tests and plugin validation.
- `./gradlew runtimeTest -Pmodkit.test.acceptEula=true`: game runtime tests.
- `./gradlew publishToMavenLocal`: install the plugins locally.

Runtime tests need a graphical session and acceptance of the Minecraft EULA.

## Using ModKit

ModKit is not published yet. Configure a consumer using the
[setup guide](docs/configuration.md), then run from that mod's directory:

```sh
./gradlew -Pmodkit.includeBuild=../bvengo-modkit buildAll
```

See [Minecraft compatibility](docs/compatibility.md) for version ranges and
independent dependency baselines.
