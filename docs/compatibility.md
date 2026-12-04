# Minecraft compatibility

Compilation targets, supported runtime releases and dependency baselines are
declared independently.

## Compilation targets

Build targets select the exact Minecraft version used for compilation. Strings
can name a release or select a range from ModKit's embedded stable release
inventory. For example, `minecraft = [">=26.1 <26.2", "26.3"]` builds separate
26.1, 26.1.1, 26.1.2 and 26.3 targets for each declared loader. Overlapping target
selections are rejected. Snapshots, prereleases and release candidates are not
selected. New releases require an updated inventory and explicit dependency pins.

## Binary compatibility

One binary can support several tested releases without compiling duplicate JARs.
Keep its compilation baseline in `[targets]`, then declare its compatibility:

```toml
[targets]
minecraft = ["26.1", "26.2", "26.3"]
loaders = ["fabric", "neoforge"]
vcs = "26.3-fabric"

[compatibility."26.1"]
minecraft = ">=26.1 <=26.1.2"
```

This compiles three binaries per loader. The 26.1 binary advertises exactly
26.1, 26.1.1 and 26.1.2. Other targets advertise only their compilation release
unless explicitly configured. The compatibility selection must include the
compilation baseline. Fabric metadata uses an array of exact predicates and
NeoForge metadata uses a union of exact Maven ranges. These declarations do not
automatically prove binary compatibility. Test the same binary on every selected
release before publishing it.

### Loader-native overrides

Existing loader-native compatibility declarations remain available:
`fabric = ">=26.1 <26.2"` and `neoforge = "[26.1,26.2)"`. They cannot be combined
with `minecraft` in the same compatibility table. Native ranges are passed through
and are not limited to the stable inventory.

## Dependency versions

Each mod declares its own compatibility. Dependency artifact versions remain
independent. A mod compiled against 26.1.1 can use ModCore's 26.1 binary if that
binary supports the required game versions. Patch-target registry pins currently
select `0.1.0-mc26.1`. An explicit dependency override can select a different
library baseline without changing the mod's own compatibility:

```toml
[overrides.minecraft."26.1.1".dependencies]
modcore = "0.1.0-mc26.1"
```

## Release report

`buildAll` also writes `build/modkit/compatibility.json`. Run
`generateCompatibilityReport` to produce it independently. It records compilation
baselines, declared stable versions, loader pins and dependency coordinates for
each binary. Native ranges are recorded separately with a null stable-version
list. The report describes declarations, not runtime test results. Release tools
should use the stable-version lists rather than interpreting artifact filenames.
