# Dimensional Doors: Thread Ripper

A Minecraft 1.20.1 Forge/Fabric fork of [Dimensional Doors](https://github.com/DimensionalDevelopment/DimDoors), with white dimensional rifts, spreading instability, destructive rift growth, rift mergers, the Thread Ripper blade, and upgraded containment tools.

See [THREAD-RIPPER.md](THREAD-RIPPER.md) for controls, configuration, crafting, build instructions and test guidance.

## Build

Use a full JDK 17, Git, and an internet connection for Gradle dependencies.

```sh
./gradlew :forge:build
# Or for Fabric:
./gradlew :fabric:build
```

The Gradle wrapper and build configuration are included. Architectury API and Cloth Config remain external dependencies. No downloaded dependency caches are included in this repository. Do not combine this fork with an upstream Dimensional Doors JAR in the same installation.

## License

GPLv3; see [LICENSE.md](LICENSE.md). The original project and contributors retain their attribution.
